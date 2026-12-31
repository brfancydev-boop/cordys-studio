package cn.cordys.crm.delivery.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.delivery.constants.DeliveryConstants;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.constants.DeliveryMemberRole;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneCommand;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.constants.DeliveryReceiptCommand;
import cn.cordys.crm.delivery.domain.DeliveryMember;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.domain.DeliveryReceipt;
import cn.cordys.crm.delivery.domain.DeliveryRevision;
import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;
import cn.cordys.crm.delivery.dto.request.DeliveryRevisionSubmitRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryRevisionFileResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryRevisionSubmitResponse;
import cn.cordys.crm.delivery.mapper.ExtDeliveryMilestoneMapper;
import cn.cordys.crm.delivery.mapper.ExtDeliveryProjectMapper;
import cn.cordys.crm.delivery.mapper.ExtDeliveryReceiptMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 交付版本提交命令服务。
 * <p>
 * 提交是带请求号幂等的事务命令，执行顺序固定为：参数与请求号校验 → 锁项目行 → 重新校验权限 → 查回执
 * （同键同载荷回放、同键异载荷 409/101409）→ 锁里程碑并校验状态与 expectedVersion → 条件更新里程碑 →
 * 插入版本 → 绑定版本附件 → 写 REVISION_SUBMITTED 事件 → 写回执。任一步失败整体回滚，不留下部分版本、
 * 事件或回执；同键并发撞回执唯一键时回滚后在新事务重查回执再决定回放或拒绝。
 * <p>
 * W04.3 起生产上下文由 {@link DeliveryRevisionFileBinderImpl} 接入临时文件转正与正式绑定；HTTP 提交入口
 * 仍在 W04.4 开放。临时文件校验在事务前完成（失败不写库），同请求重放优先于临时文件失效与已使用校验。
 */
@Service
public class DeliveryRevisionService {

    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");
    private static final Pattern TEMP_FILE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    @Resource
    private BaseMapper<DeliveryRevision> revisionMapper;
    @Resource
    private BaseMapper<DeliveryReceipt> receiptMapper;
    @Resource
    private BaseMapper<DeliveryMember> memberMapper;
    @Resource
    private ExtDeliveryProjectMapper extProjectMapper;
    @Resource
    private ExtDeliveryMilestoneMapper extMilestoneMapper;
    @Resource
    private ExtDeliveryReceiptMapper extReceiptMapper;
    @Resource
    private DeliveryAccessService accessService;
    @Resource
    private DeliveryEventService eventService;
    @Resource
    private DeliveryRevisionFileValidator fileValidator;
    @Resource
    private PlatformTransactionManager transactionManager;
    @Autowired(required = false)
    private DeliveryRevisionFileBinder fileBinder;

    /**
     * 提交或重交版本。
     * <p>
     * 本方法不声明式开启事务，而是用编程式事务显式控制隔离级别与提交/回滚边界，以便在回执唯一键冲突回滚后
     * 开启新事务重查回执。
     *
     * @param request 提交请求（milestoneId、expectedVersion、summary、tempFileIds、requestId）
     * @param userId  当前用户ID（交付成员）
     * @param orgId   当前组织ID
     * @return 新版本信息；同请求重放时返回原版本引用并标记 {@code replayed=true}
     */
    public DeliveryRevisionSubmitResponse submitRevision(DeliveryRevisionSubmitRequest request, String userId,
            String orgId) {
        SubmitCommand command = normalizeCommand(request);
        DeliveryRevisionFileBinder binder = fileBinder;
        if (binder == null) {
            throw DeliveryErrors.invalidParam("delivery.file.unavailable");
        }
        // 锁前校验临时文件；失败原因暂存，进入事务后先完成权限与回执判定：
        // 同键同载荷回放即使临时文件已过期/已使用也返回原结果引用，新请求则按该失败原因拒绝。
        List<DeliveryRevisionFileValidator.ValidatedFile> validatedFiles;
        RuntimeException validationFailure = null;
        try {
            validatedFiles = fileValidator.validate(orgId, userId, command.tempFileIds());
        } catch (RuntimeException e) {
            validatedFiles = null;
            validationFailure = e;
        }
        final List<DeliveryRevisionFileValidator.ValidatedFile> filesForBind = validatedFiles;
        final RuntimeException pendingValidationError = validationFailure;
        try {
            DeliveryRevisionSubmitResponse response = newTransaction().execute(
                    status -> submitInTransaction(command, userId, orgId, binder, filesForBind,
                            pendingValidationError));
            if (response == null) {
                throw new IllegalStateException("submit transaction returned no response");
            }
            return response;
        } catch (DataIntegrityViolationException e) {
            return resolveDuplicateReceipt(command, userId, orgId, e);
        }
    }

    /**
     * 事务内提交：锁项目行 → 权限 → 回执 → 锁里程碑 → 状态与版本校验 → 条件更新 → 版本/附件/事件/回执。
     */
    private DeliveryRevisionSubmitResponse submitInTransaction(SubmitCommand command, String userId, String orgId,
            DeliveryRevisionFileBinder binder, List<DeliveryRevisionFileValidator.ValidatedFile> validatedFiles,
            RuntimeException pendingValidationError) {
        String projectId = extMilestoneMapper.selectProjectId(command.milestoneId(), orgId);
        if (projectId == null) {
            throw DeliveryErrors.resourceInvisible();
        }
        DeliveryProject project = extProjectMapper.selectForUpdate(projectId, orgId);
        Customer customer = accessService.requireDelivererAccess(project, userId, orgId);

        String payloadHash = DeliveryPayloadHasher.submitHash(projectId, command.milestoneId(),
                command.expectedVersion(), command.summary(), command.tempFileIds());
        // 回执必须在状态校验之前查询：已成功的旧请求即使里程碑状态已推进也返回原结果引用
        DeliveryReceipt existingReceipt = extReceiptMapper.selectByRequest(orgId, userId,
                DeliveryReceiptCommand.SUBMIT_REVISION.name(), command.requestId());
        if (existingReceipt != null) {
            return replayOrConflict(existingReceipt, payloadHash, orgId);
        }
        // 新请求才校验临时文件失败与已使用；回放不读取临时文件内容，也不要求临时目录仍存在
        if (pendingValidationError != null) {
            throw pendingValidationError;
        }
        if (validatedFiles == null || validatedFiles.size() != command.tempFileIds().size()) {
            throw new IllegalStateException("validated revision files are required for submission");
        }
        fileValidator.requireUnused(command.tempFileIds());

        DeliveryMilestone milestone = extMilestoneMapper.selectForUpdate(command.milestoneId(), orgId, projectId);
        if (milestone == null) {
            throw DeliveryErrors.notFound();
        }
        DeliveryProjectStatus projectStatus = DeliveryProjectStatus.valueOf(project.getStatus());
        DeliveryMilestoneStatus fromStatus = DeliveryMilestoneStatus.valueOf(milestone.getStatus());
        DeliveryMilestoneStatus toStatus = DeliveryWorkflowRules.transition(projectStatus, fromStatus,
                DeliveryMilestoneCommand.SUBMIT);
        DeliveryWorkflowRules.requireExpectedVersion(milestone.getLockVersion(), command.expectedVersion());

        int currentRevisionNo = milestone.getRevisionNo() == null ? 0 : milestone.getRevisionNo();
        String criteriaSnapshot = DeliveryWorkflowRules.resolveCriteriaSnapshot(currentRevisionNo,
                milestone.getCriteria(), frozenCriteriaSnapshot(orgId, milestone, currentRevisionNo));
        requireAvailableReviewer(orgId, projectId, customer, userId);

        long now = System.currentTimeMillis();
        String revisionId = IDGenerator.nextStr();
        int revisionNo = DeliveryWorkflowRules.nextRevisionNo(currentRevisionNo);
        int updated = extMilestoneMapper.submitRevision(milestone.getId(), orgId, projectId, revisionId, revisionNo,
                command.expectedVersion(), currentRevisionNo, userId, now);
        if (updated != 1) {
            // 行锁与条件更新双保险：影响行数不为 1 说明状态/版本已变化，整体回滚
            throw DeliveryErrors.conflict("delivery.conflict.revision_changed");
        }

        DeliveryRevision revision = buildRevision(revisionId, milestone.getId(), revisionNo, command.summary(),
                criteriaSnapshot, userId, orgId, now);
        revisionMapper.insert(revision);

        DeliveryRevisionFileBinder.BindCommand bindCommand = new DeliveryRevisionFileBinder.BindCommand(orgId,
                projectId, milestone.getId(), revisionId, command.requestId(), userId, command.tempFileIds(),
                now, validatedFiles);
        List<DeliveryRevisionFile> files = binder.bind(bindCommand);
        if (files == null || files.size() != command.tempFileIds().size()) {
            throw new IllegalStateException("revision file binder returned an unexpected file count");
        }

        eventService.recordRevisionSubmitted(orgId, projectId, milestone.getId(), revisionId, userId,
                fromStatus.name(), toStatus.name(), command.requestId(), now);

        DeliveryReceipt receipt = new DeliveryReceipt();
        receipt.setId(IDGenerator.nextStr());
        receipt.setActorId(userId);
        receipt.setCommand(DeliveryReceiptCommand.SUBMIT_REVISION.name());
        receipt.setRequestId(command.requestId());
        receipt.setPayloadHash(payloadHash);
        receipt.setResultRef(revisionId);
        receipt.setOrganizationId(orgId);
        applyAudit(receipt, userId, now);
        receiptMapper.insert(receipt);

        return buildResponse(revision, milestone.getLockVersion() + 1, toStatus.name(), files, false);
    }

    /**
     * 处理回执唯一键冲突：回滚后在新事务重查回执，同载荷回放、异载荷 409/101409；若查不到回执说明冲突不来自回执，原样抛出。
     */
    private DeliveryRevisionSubmitResponse resolveDuplicateReceipt(SubmitCommand command, String userId,
            String orgId, DataIntegrityViolationException original) {
        DuplicateResolution resolution;
        try {
            resolution = newTransaction().execute(status -> {
                String projectId = extMilestoneMapper.selectProjectId(command.milestoneId(), orgId);
                if (projectId == null) {
                    return new DuplicateResolution(null, false);
                }
                String payloadHash = DeliveryPayloadHasher.submitHash(projectId, command.milestoneId(),
                        command.expectedVersion(), command.summary(), command.tempFileIds());
                DeliveryReceipt found = extReceiptMapper.selectByRequest(orgId, userId,
                        DeliveryReceiptCommand.SUBMIT_REVISION.name(), command.requestId());
                if (found == null) {
                    return new DuplicateResolution(null, false);
                }
                return new DuplicateResolution(found, payloadHash.equals(found.getPayloadHash()));
            });
        } catch (RuntimeException retryFailure) {
            throw original;
        }
        if (resolution == null || resolution.receipt() == null) {
            throw original;
        }
        return replayOrConflict(resolution.receipt(), resolution.matchesPayload(), orgId);
    }

    private DeliveryRevisionSubmitResponse replayOrConflict(DeliveryReceipt receipt, boolean payloadMatches,
            String orgId) {
        if (!payloadMatches) {
            throw DeliveryErrors.requestConflict();
        }
        return replayResponse(receipt, orgId);
    }

    private DeliveryRevisionSubmitResponse replayOrConflict(DeliveryReceipt receipt, String payloadHash,
            String orgId) {
        return replayOrConflict(receipt, payloadHash.equals(receipt.getPayloadHash()), orgId);
    }

    /**
     * 构造同请求重放响应：只返回不可变事实（版本ID、里程碑ID、版本序号、提交时间）并标记 {@code replayed=true}。
     */
    private DeliveryRevisionSubmitResponse replayResponse(DeliveryReceipt receipt, String orgId) {
        DeliveryRevision revision = revisionMapper.selectByPrimaryKey(receipt.getResultRef());
        if (revision == null || !orgId.equals(revision.getOrganizationId())) {
            throw new IllegalStateException("receipt result revision is missing");
        }
        DeliveryRevisionSubmitResponse response = new DeliveryRevisionSubmitResponse();
        response.setRevisionId(revision.getId());
        response.setMilestoneId(revision.getMilestoneId());
        response.setRevisionNo(revision.getRevisionNo());
        response.setSubmittedAt(revision.getSubmittedAt());
        response.setReplayed(true);
        return response;
    }

    private String frozenCriteriaSnapshot(String orgId, DeliveryMilestone milestone, int currentRevisionNo) {
        if (currentRevisionNo == 0) {
            return null;
        }
        DeliveryRevision example = new DeliveryRevision();
        example.setOrganizationId(orgId);
        example.setMilestoneId(milestone.getId());
        example.setRevisionNo(currentRevisionNo);
        DeliveryRevision latest = revisionMapper.selectOne(example);
        return latest == null ? null : latest.getCriteriaSnapshot();
    }

    /**
     * 提交时必须存在至少一名可用验收人：角色为 REVIEWER、同组织、当前客户对其可读、且不是本次提交人。
     */
    private void requireAvailableReviewer(String orgId, String projectId, Customer customer, String submitterId) {
        DeliveryMember example = new DeliveryMember();
        example.setOrganizationId(orgId);
        example.setProjectId(projectId);
        List<DeliveryMember> members = memberMapper.select(example);
        if (members == null || members.isEmpty()) {
            throw DeliveryErrors.conflict("delivery.conflict.reviewer_unavailable");
        }
        boolean available = members.stream()
                .filter(member -> DeliveryMemberRole.REVIEWER.name().equals(member.getRole()))
                .map(DeliveryMember::getUserId)
                .filter(userId -> userId != null && !userId.equals(submitterId))
                .anyMatch(userId -> accessService.isOrganizationUser(userId, orgId)
                        && accessService.isCustomerReadableForUser(customer, userId, orgId));
        if (!available) {
            throw DeliveryErrors.conflict("delivery.conflict.reviewer_unavailable");
        }
    }

    private DeliveryRevision buildRevision(String revisionId, String milestoneId, int revisionNo, String summary,
            String criteriaSnapshot, String userId, String orgId, long now) {
        DeliveryRevision revision = new DeliveryRevision();
        revision.setId(revisionId);
        revision.setMilestoneId(milestoneId);
        revision.setRevisionNo(revisionNo);
        revision.setSummary(summary);
        revision.setCriteriaSnapshot(criteriaSnapshot);
        revision.setSubmittedBy(userId);
        revision.setSubmittedAt(now);
        revision.setOrganizationId(orgId);
        revision.setCreateTime(now);
        revision.setUpdateTime(now);
        revision.setCreateUser(userId);
        revision.setUpdateUser(userId);
        return revision;
    }

    private DeliveryRevisionSubmitResponse buildResponse(DeliveryRevision revision, int lockVersion, String status,
            List<DeliveryRevisionFile> files, boolean replayed) {
        DeliveryRevisionSubmitResponse response = new DeliveryRevisionSubmitResponse();
        response.setRevisionId(revision.getId());
        response.setMilestoneId(revision.getMilestoneId());
        response.setRevisionNo(revision.getRevisionNo());
        response.setStatus(status);
        response.setLockVersion(lockVersion);
        response.setSubmittedAt(revision.getSubmittedAt());
        response.setReplayed(replayed);
        List<DeliveryRevisionFileResponse> fileResponses = new ArrayList<>(files.size());
        for (DeliveryRevisionFile file : files) {
            DeliveryRevisionFileResponse fileResponse = new DeliveryRevisionFileResponse();
            fileResponse.setAttachmentId(file.getAttachmentId());
            fileResponse.setFileName(file.getFileName());
            fileResponse.setSize(file.getSize());
            fileResponse.setSha256(file.getSha256());
            fileResponses.add(fileResponse);
        }
        response.setFiles(fileResponses);
        return response;
    }

    private void applyAudit(cn.cordys.common.domain.BaseModel model, String userId, long now) {
        model.setCreateTime(now);
        model.setUpdateTime(now);
        model.setCreateUser(userId);
        model.setUpdateUser(userId);
    }

    private TransactionTemplate newTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private SubmitCommand normalizeCommand(DeliveryRevisionSubmitRequest request) {
        if (request == null) {
            throw DeliveryErrors.invalidParam("delivery.param.invalid");
        }
        String milestoneId = StringUtils.trimToNull(request.getMilestoneId());
        if (milestoneId == null) {
            throw DeliveryErrors.invalidParam("delivery.param.milestone_required");
        }
        if (request.getExpectedVersion() == null) {
            throw DeliveryErrors.invalidParam("delivery.param.expected_version_required");
        }
        String summary = StringUtils.trimToEmpty(request.getSummary());
        if (summary.isEmpty()) {
            throw DeliveryErrors.invalidParam("delivery.param.summary_required");
        }
        if (summary.length() > DeliveryConstants.REVISION_SUMMARY_MAX_LENGTH) {
            throw DeliveryErrors.invalidParam("delivery.param.summary_too_long");
        }
        String requestId = request.getRequestId();
        if (requestId == null || !REQUEST_ID_PATTERN.matcher(requestId).matches()) {
            throw DeliveryErrors.invalidParam("delivery.request_id.invalid");
        }
        List<String> tempFileIds = normalizeTempFileIds(request.getTempFileIds());
        return new SubmitCommand(milestoneId, request.getExpectedVersion(), summary, requestId, tempFileIds);
    }

    private List<String> normalizeTempFileIds(List<String> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw DeliveryErrors.invalidParam("delivery.param.files_required");
        }
        if (rawIds.size() > DeliveryConstants.MAX_FILES_PER_REVISION) {
            throw DeliveryErrors.invalidParam("delivery.param.files_too_many");
        }
        List<String> ids = new ArrayList<>(rawIds.size());
        Set<String> seen = new HashSet<>();
        for (String rawId : rawIds) {
            String id = StringUtils.trimToEmpty(rawId);
            if (id.isEmpty() || id.length() > DeliveryConstants.TEMP_FILE_ID_MAX_LENGTH
                    || !TEMP_FILE_ID_PATTERN.matcher(id).matches()) {
                throw DeliveryErrors.invalidParam("delivery.param.file_id_invalid");
            }
            if (!seen.add(id)) {
                throw DeliveryErrors.invalidParam("delivery.param.files_duplicate");
            }
            ids.add(id);
        }
        return ids;
    }

    private record SubmitCommand(String milestoneId, int expectedVersion, String summary, String requestId,
            List<String> tempFileIds) {
    }

    private record DuplicateResolution(DeliveryReceipt receipt, boolean matchesPayload) {
    }
}

package cn.cordys.crm.delivery.service;

import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.service.UserQueryService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.delivery.constants.DeliveryConstants;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.constants.DeliveryMemberRole;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryMember;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.dto.request.DeliveryMemberItemRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryMemberSaveRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryProjectAddRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryProjectPageRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryMemberResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryMemberSaveResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectAddResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectListResponse;
import cn.cordys.crm.delivery.mapper.ExtDeliveryMemberMapper;
import cn.cordys.crm.delivery.mapper.ExtDeliveryProjectMapper;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 交付项目服务：创建项目、按客户查询项目、全量替换成员。
 * <p>
 * 创建项目与成员替换在业务写同一事务内写入 {@code delivery_event} 事件（项目创建、成员新增/移除/角色变更）。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class DeliveryProjectService {

    @Resource
    private BaseMapper<DeliveryProject> projectMapper;
    @Resource
    private BaseMapper<DeliveryMember> memberMapper;
    @Resource
    private BaseMapper<DeliveryMilestone> milestoneMapper;
    @Resource
    private ExtDeliveryProjectMapper extProjectMapper;
    @Resource
    private ExtDeliveryMemberMapper extMemberMapper;
    @Resource
    private DeliveryAccessService accessService;
    @Resource
    private DeliveryEventService eventService;
    @Resource
    private UserQueryService userQueryService;

    /**
     * 创建交付项目。负责人固定绑定当前会话用户，组织取当前组织；请求体中的负责人或组织字段一律忽略。
     *
     * @param request 创建请求（customerId、name）
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     * @return 新项目的基本信息
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public DeliveryProjectAddResponse addProject(DeliveryProjectAddRequest request, String userId, String orgId) {
        if (request == null) {
            throw DeliveryErrors.invalidParam("delivery.param.invalid");
        }
        String customerId = StringUtils.trimToNull(request.getCustomerId());
        if (customerId == null) {
            throw DeliveryErrors.invalidParam("delivery.param.customer_required");
        }
        String name = normalizeProjectName(request.getName());
        Customer customer = accessService.requireCreatableCustomer(customerId, orgId, userId);

        long now = System.currentTimeMillis();
        DeliveryProject project = new DeliveryProject();
        project.setId(IDGenerator.nextStr());
        project.setCustomerId(customer.getId());
        project.setName(name);
        project.setOwnerId(userId);
        project.setStatus(DeliveryProjectStatus.ACTIVE.name());
        project.setLockVersion(0);
        project.setOrganizationId(orgId);
        project.setCreateTime(now);
        project.setUpdateTime(now);
        project.setCreateUser(userId);
        project.setUpdateUser(userId);
        projectMapper.insert(project);
        eventService.recordProjectCreated(orgId, project.getId(), userId, now);

        DeliveryProjectAddResponse response = new DeliveryProjectAddResponse();
        response.setId(project.getId());
        response.setCustomerId(project.getCustomerId());
        response.setName(project.getName());
        response.setOwnerId(project.getOwnerId());
        response.setStatus(project.getStatus());
        response.setLockVersion(project.getLockVersion());
        return response;
    }

    /**
     * 按客户分页查询当前用户可见的交付项目。非成员在 SQL 层被过滤，得到空列表且不泄漏项目名称或数量。
     *
     * @param request 分页请求（customerId、keyword、current、pageSize）
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     * @return 当前页项目；负责人名称批量补齐
     */
    public Pager<List<DeliveryProjectListResponse>> pageProjects(DeliveryProjectPageRequest request, String userId,
            String orgId) {
        if (request == null) {
            throw DeliveryErrors.invalidParam("delivery.param.invalid");
        }
        String customerId = StringUtils.trimToNull(request.getCustomerId());
        if (customerId == null) {
            throw DeliveryErrors.invalidParam("delivery.param.customer_required");
        }
        // 先确认客户可读；非成员但客户可读时继续查询，SQL 会返回空结果
        accessService.requireReadableCustomer(customerId, orgId, userId);
        String keyword = StringUtils.trimToNull(request.getKeyword());

        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<DeliveryProjectListResponse> projects = extProjectMapper.pageProjects(customerId, keyword, orgId, userId);
        fillOwnerNames(projects);
        return PageUtils.setPageInfo(page, projects);
    }

    /**
     * 全量替换项目成员清单。
     * <p>
     * 写流程固定为：锁项目行 → 重读并校验可见性/客户可读/负责人 → 校验状态与 expectedVersion →
     * 校验成员（同组织、可读客户、无重复、不含负责人、待审时保留验收人）→ 条件递增锁版本 → 先删后插成员。
     * 任一环节失败整体回滚；项目行锁与条件更新共同防止并发覆盖。
     *
     * @param request 替换请求（projectId、expectedVersion、members）
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     * @return 替换后的锁版本与成员清单
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public DeliveryMemberSaveResponse saveMembers(DeliveryMemberSaveRequest request, String userId, String orgId) {
        if (request == null) {
            throw DeliveryErrors.invalidParam("delivery.param.invalid");
        }
        String projectId = StringUtils.trimToNull(request.getProjectId());
        if (projectId == null) {
            throw DeliveryErrors.invalidParam("delivery.param.project_required");
        }
        if (request.getExpectedVersion() == null) {
            throw DeliveryErrors.invalidParam("delivery.param.expected_version_required");
        }
        if (request.getMembers() == null) {
            throw DeliveryErrors.invalidParam("delivery.param.members_required");
        }
        List<MemberSpec> specs = parseMemberSpecs(request.getMembers());

        DeliveryProject project = extProjectMapper.selectForUpdate(projectId, orgId);
        Customer customer = accessService.requireOwnerWriteAccess(project, userId, orgId);
        accessService.requireProjectActive(project);
        requireExpectedVersion(project, request.getExpectedVersion());

        if (specs.stream().anyMatch(spec -> spec.userId().equals(project.getOwnerId()))) {
            throw DeliveryErrors.invalidParam("delivery.param.member_is_owner");
        }
        for (MemberSpec spec : specs) {
            if (!accessService.isOrganizationUser(spec.userId(), orgId)) {
                throw DeliveryErrors.invalidParam("delivery.param.member_not_in_org");
            }
            if (!accessService.isCustomerReadableForUser(customer, spec.userId(), orgId)) {
                throw DeliveryErrors.invalidParam("delivery.param.member_customer_unreadable");
            }
        }
        // 存在待审里程碑时必须保留至少一名验收人；成员已逐个校验客户可读，因此 REVIEWER 即具备可用条件
        if (countInReviewMilestones(projectId, orgId) > 0
                && specs.stream().noneMatch(spec -> DeliveryMemberRole.REVIEWER.name().equals(spec.role()))) {
            throw DeliveryErrors.invalidParam("delivery.param.reviewer_required");
        }

        long now = System.currentTimeMillis();
        int updated = extProjectMapper.increaseLockVersion(projectId, orgId, request.getExpectedVersion(), userId, now);
        if (updated != 1) {
            throw DeliveryErrors.conflict("delivery.conflict.version_stale");
        }
        // 旧清单在同一项目行锁内读取，用于计算成员事件差异；随后先删后插新清单
        List<DeliveryMember> existingMembers = listMembers(orgId, projectId);
        extMemberMapper.deleteByProject(orgId, projectId);
        List<DeliveryMember> rows = new ArrayList<>(specs.size());
        for (MemberSpec spec : specs) {
            DeliveryMember member = new DeliveryMember();
            member.setId(IDGenerator.nextStr());
            member.setProjectId(projectId);
            member.setUserId(spec.userId());
            member.setRole(spec.role());
            member.setOrganizationId(orgId);
            member.setCreateTime(now);
            member.setUpdateTime(now);
            member.setCreateUser(userId);
            member.setUpdateUser(userId);
            rows.add(member);
        }
        if (!rows.isEmpty()) {
            memberMapper.batchInsert(rows);
        }
        eventService.recordMemberChanges(orgId, projectId, userId, diffMembers(existingMembers, specs), now);

        return buildMemberSaveResponse(projectId, project.getLockVersion() + 1, specs);
    }

    private List<DeliveryMember> listMembers(String orgId, String projectId) {
        DeliveryMember example = new DeliveryMember();
        example.setOrganizationId(orgId);
        example.setProjectId(projectId);
        List<DeliveryMember> rows = memberMapper.select(example);
        return rows == null ? List.of() : rows;
    }

    /**
     * 对比旧成员清单与新成员清单，按「移除/角色变更（按旧清单顺序）→ 新增（按新清单顺序）」生成事件差异。
     *
     * @param existingMembers 替换前的成员行
     * @param specs           替换后的成员清单
     * @return 成员事件差异
     */
    private List<DeliveryEventService.MemberChange> diffMembers(List<DeliveryMember> existingMembers,
            List<MemberSpec> specs) {
        Map<String, String> oldRoles = new LinkedHashMap<>();
        for (DeliveryMember member : existingMembers) {
            oldRoles.put(member.getUserId(), member.getRole());
        }
        Map<String, String> newRoles = new LinkedHashMap<>();
        for (MemberSpec spec : specs) {
            newRoles.put(spec.userId(), spec.role());
        }
        List<DeliveryEventService.MemberChange> changes = new ArrayList<>();
        for (Map.Entry<String, String> old : oldRoles.entrySet()) {
            String newRole = newRoles.get(old.getKey());
            if (newRole == null) {
                changes.add(DeliveryEventService.MemberChange.removed(old.getKey(), old.getValue()));
            } else if (!newRole.equals(old.getValue())) {
                changes.add(DeliveryEventService.MemberChange.roleChanged(old.getKey(), old.getValue(), newRole));
            }
        }
        for (Map.Entry<String, String> added : newRoles.entrySet()) {
            if (!oldRoles.containsKey(added.getKey())) {
                changes.add(DeliveryEventService.MemberChange.added(added.getKey(), added.getValue()));
            }
        }
        return changes;
    }

    private String normalizeProjectName(String rawName) {
        String name = StringUtils.trimToEmpty(rawName);
        if (name.isEmpty()) {
            throw DeliveryErrors.invalidParam("delivery.param.project_name_required");
        }
        if (name.length() > DeliveryConstants.PROJECT_NAME_MAX_LENGTH) {
            throw DeliveryErrors.invalidParam("delivery.param.project_name_too_long");
        }
        return name;
    }

    private void requireExpectedVersion(DeliveryProject project, Integer expectedVersion) {
        if (!expectedVersion.equals(project.getLockVersion())) {
            throw DeliveryErrors.conflict("delivery.conflict.version_stale");
        }
    }

    private long countInReviewMilestones(String projectId, String orgId) {
        DeliveryMilestone example = new DeliveryMilestone();
        example.setOrganizationId(orgId);
        example.setProjectId(projectId);
        example.setStatus(DeliveryMilestoneStatus.IN_REVIEW.name());
        Long count = milestoneMapper.countByExample(example);
        return count == null ? 0L : count;
    }

    private List<MemberSpec> parseMemberSpecs(List<DeliveryMemberItemRequest> items) {
        List<MemberSpec> specs = new ArrayList<>(items.size());
        Set<String> userIds = new HashSet<>();
        for (DeliveryMemberItemRequest item : items) {
            if (item == null) {
                throw DeliveryErrors.invalidParam("delivery.param.invalid");
            }
            String targetUserId = StringUtils.trimToNull(item.getUserId());
            if (targetUserId == null) {
                throw DeliveryErrors.invalidParam("delivery.param.member_user_required");
            }
            String role = StringUtils.trimToNull(item.getRole());
            if (!DeliveryMemberRole.DELIVERER.name().equals(role)
                    && !DeliveryMemberRole.REVIEWER.name().equals(role)) {
                throw DeliveryErrors.invalidParam("delivery.param.member_role_invalid");
            }
            if (!userIds.add(targetUserId)) {
                throw DeliveryErrors.invalidParam("delivery.param.member_duplicate");
            }
            specs.add(new MemberSpec(targetUserId, role));
        }
        return specs;
    }

    private DeliveryMemberSaveResponse buildMemberSaveResponse(String projectId, Integer lockVersion,
            List<MemberSpec> specs) {
        List<String> userIds = specs.stream().map(MemberSpec::userId).toList();
        Map<String, String> userNameMap = userQueryService.getUserNameMap(userIds);
        List<DeliveryMemberResponse> members = new ArrayList<>(specs.size());
        for (MemberSpec spec : specs) {
            DeliveryMemberResponse member = new DeliveryMemberResponse();
            member.setUserId(spec.userId());
            member.setUserName(userNameMap.get(spec.userId()));
            member.setRole(spec.role());
            members.add(member);
        }
        DeliveryMemberSaveResponse response = new DeliveryMemberSaveResponse();
        response.setProjectId(projectId);
        response.setLockVersion(lockVersion);
        response.setMembers(members);
        return response;
    }

    private void fillOwnerNames(List<DeliveryProjectListResponse> projects) {
        if (projects.isEmpty()) {
            return;
        }
        List<String> ownerIds = projects.stream()
                .map(DeliveryProjectListResponse::getOwnerId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        Map<String, String> userNameMap = userQueryService.getUserNameMap(ownerIds);
        projects.forEach(project -> project.setOwnerName(userNameMap.get(project.getOwnerId())));
    }

    private record MemberSpec(String userId, String role) {
    }
}

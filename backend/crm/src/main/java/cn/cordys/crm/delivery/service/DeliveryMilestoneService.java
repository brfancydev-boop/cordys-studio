package cn.cordys.crm.delivery.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.delivery.constants.DeliveryConstants;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.dto.request.DeliveryMilestoneAddRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryMilestoneAddResponse;
import cn.cordys.crm.delivery.mapper.ExtDeliveryProjectMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 交付里程碑服务。当前提供新增里程碑并在同一事务内写创建事件；提交/验收等状态迁移命令在后续任务实现。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class DeliveryMilestoneService {

    @Resource
    private BaseMapper<DeliveryMilestone> milestoneMapper;
    @Resource
    private ExtDeliveryProjectMapper extProjectMapper;
    @Resource
    private DeliveryAccessService accessService;
    @Resource
    private DeliveryEventService eventService;

    /**
     * 在 ACTIVE 项目下新增里程碑。
     * <p>
     * 写流程：锁项目行 → 校验可见性/客户可读/负责人 → 校验项目 ACTIVE → 插入初始状态为 OPEN 的里程碑。
     * 项目行锁保证与归档、成员替换等写命令串行；新里程碑不改变项目锁版本。
     *
     * @param request 新增请求（projectId、title、criteria）
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     * @return 新里程碑信息
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public DeliveryMilestoneAddResponse addMilestone(DeliveryMilestoneAddRequest request, String userId, String orgId) {
        if (request == null) {
            throw DeliveryErrors.invalidParam("delivery.param.invalid");
        }
        String projectId = StringUtils.trimToNull(request.getProjectId());
        if (projectId == null) {
            throw DeliveryErrors.invalidParam("delivery.param.project_required");
        }
        String title = normalizeTitle(request.getTitle());
        String criteria = normalizeCriteria(request.getCriteria());

        DeliveryProject project = extProjectMapper.selectForUpdate(projectId, orgId);
        accessService.requireOwnerWriteAccess(project, userId, orgId);
        accessService.requireProjectActive(project);

        long now = System.currentTimeMillis();
        DeliveryMilestone milestone = new DeliveryMilestone();
        milestone.setId(IDGenerator.nextStr());
        milestone.setProjectId(projectId);
        milestone.setTitle(title);
        milestone.setCriteria(criteria);
        milestone.setStatus(DeliveryMilestoneStatus.OPEN.name());
        // 新建时版本列保持空值，仅提交命令（W04.2）生成版本后写入当前版本/已通过版本
        milestone.setCurrentRevisionId(null);
        milestone.setAcceptedRevisionId(null);
        milestone.setRevisionNo(0);
        milestone.setLockVersion(0);
        milestone.setOrganizationId(orgId);
        milestone.setCreateTime(now);
        milestone.setUpdateTime(now);
        milestone.setCreateUser(userId);
        milestone.setUpdateUser(userId);
        milestoneMapper.insert(milestone);
        eventService.recordMilestoneCreated(orgId, projectId, milestone.getId(), userId, now);

        DeliveryMilestoneAddResponse response = new DeliveryMilestoneAddResponse();
        response.setId(milestone.getId());
        response.setProjectId(milestone.getProjectId());
        response.setTitle(milestone.getTitle());
        response.setCriteria(milestone.getCriteria());
        response.setStatus(milestone.getStatus());
        response.setRevisionNo(milestone.getRevisionNo());
        response.setLockVersion(milestone.getLockVersion());
        return response;
    }

    private String normalizeTitle(String rawTitle) {
        String title = StringUtils.trimToEmpty(rawTitle);
        if (title.isEmpty()) {
            throw DeliveryErrors.invalidParam("delivery.param.milestone_title_required");
        }
        if (title.length() > DeliveryConstants.MILESTONE_TITLE_MAX_LENGTH) {
            throw DeliveryErrors.invalidParam("delivery.param.milestone_title_too_long");
        }
        return title;
    }

    private String normalizeCriteria(String rawCriteria) {
        String criteria = StringUtils.trimToEmpty(rawCriteria);
        if (criteria.isEmpty()) {
            throw DeliveryErrors.invalidParam("delivery.param.criteria_required");
        }
        if (criteria.length() > DeliveryConstants.MILESTONE_CRITERIA_MAX_LENGTH) {
            throw DeliveryErrors.invalidParam("delivery.param.criteria_too_long");
        }
        return criteria;
    }
}

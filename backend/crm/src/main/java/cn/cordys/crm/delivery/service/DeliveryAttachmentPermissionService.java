package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.domain.DeliveryRevision;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 交付版本附件的独立权限分支。
 * <p>
 * 版本正式附件的 {@code sys_attachment.resource_id} 指向 {@code delivery_revision.id}。读取（预览/下载）要求：
 * 附件与版本同组织、版本所属里程碑与项目存在且同组织、当前用户是项目成员（负责人/交付成员/验收人）、
 * 当前客户可读；未知、跨组织、缺失项目/客户或已撤销成员一律 403。写入（删除/替换等）恒拒绝。
 */
@Service
public class DeliveryAttachmentPermissionService {

    @Resource
    private BaseMapper<DeliveryRevision> revisionMapper;
    @Resource
    private BaseMapper<DeliveryMilestone> milestoneMapper;
    @Resource
    private BaseMapper<DeliveryProject> projectMapper;
    @Resource
    private DeliveryAccessService accessService;

    /**
     * 判断资源ID是否指向交付版本（用于附件权限分支识别）。跨组织版本同样识别为交付资源，由读取校验拒绝。
     *
     * @param resourceId 附件资源ID
     * @return 是否存在对应版本行
     */
    public boolean isRevisionResource(String resourceId) {
        return StringUtils.isNotBlank(resourceId) && revisionMapper.selectByPrimaryKey(resourceId) != null;
    }

    /**
     * 校验当前用户可读取指定版本下的正式附件；任何不满足条件的情况统一返回 403 资源不可见。
     *
     * @param revisionId 版本ID（附件资源ID）
     * @param orgId      当前组织ID
     * @param userId     当前用户ID
     */
    public void checkRevisionReadPermission(String revisionId, String orgId, String userId) {
        if (StringUtils.isAnyBlank(revisionId, orgId, userId)) {
            throw DeliveryErrors.resourceInvisible();
        }
        DeliveryRevision revision = revisionMapper.selectByPrimaryKey(revisionId);
        if (revision == null || !orgId.equals(revision.getOrganizationId())) {
            throw DeliveryErrors.resourceInvisible();
        }
        DeliveryMilestone milestone = milestoneMapper.selectByPrimaryKey(revision.getMilestoneId());
        if (milestone == null || !orgId.equals(milestone.getOrganizationId())) {
            throw DeliveryErrors.resourceInvisible();
        }
        DeliveryProject project = projectMapper.selectByPrimaryKey(milestone.getProjectId());
        if (project == null || !orgId.equals(project.getOrganizationId())) {
            throw DeliveryErrors.resourceInvisible();
        }
        boolean projectMember = userId.equals(project.getOwnerId())
                || accessService.isProjectMember(orgId, project.getId(), userId);
        if (!projectMember) {
            throw DeliveryErrors.resourceInvisible();
        }
        // 客户转交、入公海、协作移除或审批导致不可读时立即失效（FR-28）
        accessService.requireReadableCustomer(project.getCustomerId(), orgId, userId);
    }

    /**
     * 写路径统一拒绝：版本附件不可修改、删除、替换或重挂。
     */
    public void rejectRevisionWrite() {
        throw new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("delivery.file.immutable"));
    }
}

package cn.cordys.crm.delivery.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.constants.DeliveryMemberRole;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.mapper.ExtDeliveryMemberMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 交付模块统一授权入口。
 * <p>
 * 权限位由 Controller 上的 {@code @CsPermission} 校验；本服务负责资源级判定：组织归属、客户是否当前可读、
 * 是否项目成员。所有失败统一抛出通用文案，避免向非成员泄漏项目或客户是否存在。
 */
@Service
public class DeliveryAccessService {

    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private CustomerCollaborationService customerCollaborationService;
    @Resource
    private ExtDeliveryMemberMapper extDeliveryMemberMapper;

    /**
     * 校验当前操作者对客户具备上游读权限（角色权限位、数据范围、协作人、审批状态），并返回客户。
     * 客户不存在、跨组织或不可读时统一按资源不可见拒绝。
     *
     * @param customerId 客户ID
     * @param orgId      当前组织ID
     * @param userId     当前用户ID
     * @return 通过校验的客户
     */
    public Customer requireReadableCustomer(String customerId, String orgId, String userId) {
        if (StringUtils.isAnyBlank(customerId, orgId, userId)) {
            throw DeliveryErrors.resourceInvisible();
        }
        Customer customer = customerMapper.selectByPrimaryKey(customerId);
        if (customer == null || !orgId.equals(customer.getOrganizationId())) {
            throw DeliveryErrors.resourceInvisible();
        }
        try {
            // 复用上游客户可读判定，确保数据范围、协作人、审批状态与既有规则一致
            resourcePermissionService.checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                    customerId, FormKey.CUSTOMER.getKey(), userId, orgId);
        } catch (GenericException e) {
            throw DeliveryErrors.resourceInvisible();
        }
        return customer;
    }

    /**
     * 校验客户可用于创建交付项目：在当前用户可读基础上，还必须是私海客户（非公海）。
     *
     * @param customerId 客户ID
     * @param orgId      当前组织ID
     * @param userId     当前用户ID
     * @return 通过校验的客户
     */
    public Customer requireCreatableCustomer(String customerId, String orgId, String userId) {
        Customer customer = requireReadableCustomer(customerId, orgId, userId);
        if (Boolean.TRUE.equals(customer.getInSharedPool())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("delivery.customer.in_pool"));
        }
        return customer;
    }

    /**
     * 判断目标用户当前是否可读客户，用于成员配置校验。
     * 口径：管理员放行；目标用户具备客户读权限位且数据范围覆盖客户负责人，或存在客户协作关系。
     *
     * @param customer 客户
     * @param userId   目标用户ID
     * @param orgId    组织ID
     * @return 是否可读
     */
    public boolean isCustomerReadableForUser(Customer customer, String userId, String orgId) {
        if (customer == null || StringUtils.isAnyBlank(userId, orgId)) {
            return false;
        }
        if (InternalUser.ADMIN.getValue().equals(userId)) {
            return true;
        }
        String owner = customer.getOwner();
        if (StringUtils.isNotBlank(owner)
                && dataScopeService.hasDataPermission(userId, orgId, owner,
                PermissionConstants.CUSTOMER_MANAGEMENT_READ)) {
            return true;
        }
        return customerCollaborationService.hasCollaboration(userId, customer.getId());
    }

    /**
     * 目标用户是否属于当前组织，用于成员配置校验。
     *
     * @param userId 目标用户ID
     * @param orgId  组织ID
     * @return 是否属于当前组织
     */
    public boolean isOrganizationUser(String userId, String orgId) {
        return StringUtils.isNoneBlank(userId, orgId) && dataScopeService.getOrganizationUser(userId, orgId) != null;
    }

    /**
     * 项目级写操作的统一授权：先判可见性（存在且同组织、负责人或成员），再判客户可读，最后要求负责人身份。
     * 顺序保证非成员只看到通用不可见文案，成员但非负责人得到动作不允许。
     *
     * @param project 已按组织读取或锁定的项目，可为 null
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     * @return 通过校验的客户，供后续成员可读性校验使用
     */
    public Customer requireOwnerWriteAccess(DeliveryProject project, String userId, String orgId) {
        if (project == null) {
            throw DeliveryErrors.resourceInvisible();
        }
        boolean owner = userId.equals(project.getOwnerId());
        if (!owner && !isProjectMember(orgId, project.getId(), userId)) {
            throw DeliveryErrors.resourceInvisible();
        }
        Customer customer = requireReadableCustomer(project.getCustomerId(), orgId, userId);
        if (!owner) {
            throw DeliveryErrors.actionForbidden();
        }
        return customer;
    }

    /**
     * 提交命令的统一授权：先判项目可见性（负责人或成员，否则 403 通用文案），再判客户可读，
     * 最后要求操作者是交付成员（{@code DELIVERER} 且非负责人）；负责人或验收人等已可见成员得到 403 动作不允许。
     *
     * @param project 已按组织锁定的项目，可为 null
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     * @return 通过校验的客户，供可用验收人校验使用
     */
    public Customer requireDelivererAccess(DeliveryProject project, String userId, String orgId) {
        if (project == null) {
            throw DeliveryErrors.resourceInvisible();
        }
        boolean owner = userId.equals(project.getOwnerId());
        String role = owner ? null : extDeliveryMemberMapper.selectRole(orgId, project.getId(), userId);
        if (!owner && role == null) {
            throw DeliveryErrors.resourceInvisible();
        }
        Customer customer = requireReadableCustomer(project.getCustomerId(), orgId, userId);
        if (owner || !DeliveryMemberRole.DELIVERER.name().equals(role)) {
            throw DeliveryErrors.actionForbidden();
        }
        return customer;
    }

    /**
     * 归档后项目只读，任何写命令都返回 409 状态冲突。
     *
     * @param project 项目
     */
    public void requireProjectActive(DeliveryProject project) {
        if (!DeliveryProjectStatus.ACTIVE.name().equals(project.getStatus())) {
            throw DeliveryErrors.conflict("delivery.conflict.project_closed");
        }
    }

    /**
     * 当前用户是否是项目成员（不含负责人）。
     *
     * @param orgId     组织ID
     * @param projectId 项目ID
     * @param userId    当前用户ID
     * @return 是否成员
     */
    public boolean isProjectMember(String orgId, String projectId, String userId) {
        if (StringUtils.isAnyBlank(orgId, projectId, userId)) {
            return false;
        }
        return extDeliveryMemberMapper.countMember(orgId, projectId, userId) > 0;
    }
}

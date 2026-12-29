package cn.cordys.crm.delivery.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.delivery.constants.DeliveryEventAction;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryEvent;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 交付事件写入服务。
 * <p>
 * 所有事件由业务写命令在持有项目行锁的事务内调用，本服务只追加 {@code delivery_event} 行；
 * 事务传播为 REQUIRED，与业务写同事务提交或回滚，失败时不会留下孤立的成功事件。
 */
@Service
public class DeliveryEventService {

    @Resource
    private BaseMapper<DeliveryEvent> eventMapper;

    /**
     * 追加一条交付事件。调用方必须处于受项目行锁保护的业务写事务中。
     *
     * @param organizationId 组织ID
     * @param projectId      项目ID（必填）
     * @param milestoneId    里程碑ID，可为 null
     * @param revisionId     版本ID，可为 null
     * @param actorId        操作人ID（同时写入创建人、更新人）
     * @param action         事件动作
     * @param beforeState    变更前项目或里程碑状态，可为 null
     * @param afterState     变更后项目或里程碑状态，可为 null
     * @param requestId      客户端请求号，仅提交/验收命令填写
     * @param detail         JSON 摘要，可为 null
     * @param now            事件时间（毫秒时间戳）
     */
    @Transactional(rollbackFor = Exception.class)
    public void record(String organizationId, String projectId, String milestoneId, String revisionId,
            String actorId, DeliveryEventAction action, String beforeState, String afterState,
            String requestId, String detail, long now) {
        DeliveryEvent event = new DeliveryEvent();
        event.setId(IDGenerator.nextStr());
        event.setOrganizationId(organizationId);
        event.setProjectId(projectId);
        event.setMilestoneId(milestoneId);
        event.setRevisionId(revisionId);
        event.setActorId(actorId);
        event.setAction(action.name());
        event.setBeforeState(beforeState);
        event.setAfterState(afterState);
        event.setRequestId(requestId);
        event.setDetail(detail);
        event.setCreateTime(now);
        event.setUpdateTime(now);
        event.setCreateUser(actorId);
        event.setUpdateUser(actorId);
        eventMapper.insert(event);
    }

    /**
     * 记录项目创建事件：无前态，后态为 {@code ACTIVE}。
     *
     * @param organizationId 组织ID
     * @param projectId      新项目ID
     * @param actorId        创建人ID
     * @param now            事件时间（毫秒时间戳）
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordProjectCreated(String organizationId, String projectId, String actorId, long now) {
        record(organizationId, projectId, null, null, actorId, DeliveryEventAction.PROJECT_CREATED, null,
                DeliveryProjectStatus.ACTIVE.name(), null, null, now);
    }

    /**
     * 记录里程碑创建事件：无前态，后态为 {@code OPEN}。
     *
     * @param organizationId 组织ID
     * @param projectId      所属项目ID
     * @param milestoneId    新里程碑ID
     * @param actorId        创建人ID
     * @param now            事件时间（毫秒时间戳）
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordMilestoneCreated(String organizationId, String projectId, String milestoneId, String actorId,
            long now) {
        record(organizationId, projectId, milestoneId, null, actorId, DeliveryEventAction.MILESTONE_CREATED, null,
                DeliveryMilestoneStatus.OPEN.name(), null, null, now);
    }

    /**
     * 记录版本提交事件：前后态为里程碑状态，填写版本ID与请求号。
     *
     * @param organizationId 组织ID
     * @param projectId      所属项目ID
     * @param milestoneId    里程碑ID
     * @param revisionId     新版本ID
     * @param actorId        提交人ID
     * @param beforeState    提交前里程碑状态
     * @param afterState     提交后里程碑状态
     * @param requestId      客户端请求号
     * @param now            事件时间（毫秒时间戳）
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordRevisionSubmitted(String organizationId, String projectId, String milestoneId,
            String revisionId, String actorId, String beforeState, String afterState, String requestId, long now) {
        record(organizationId, projectId, milestoneId, revisionId, actorId, DeliveryEventAction.REVISION_SUBMITTED,
                beforeState, afterState, requestId, null, now);
    }

    /**
     * 记录成员清单全量替换产生的事件：每个新增、移除或角色变更的成员各一条事件，无变化时不写事件。
     *
     * @param organizationId 组织ID
     * @param projectId      项目ID
     * @param actorId        操作人（负责人）ID
     * @param changes        成员差异清单，可为空
     * @param now            事件时间（毫秒时间戳）
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordMemberChanges(String organizationId, String projectId, String actorId,
            List<MemberChange> changes, long now) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        for (MemberChange change : changes) {
            Map<String, String> detail = new LinkedHashMap<>();
            detail.put("userId", change.userId());
            if (change.action() == DeliveryEventAction.MEMBER_ROLE_CHANGED) {
                detail.put("fromRole", change.fromRole());
                detail.put("toRole", change.toRole());
            } else {
                detail.put("role", change.role());
            }
            record(organizationId, projectId, null, null, actorId, change.action(), null, null, null,
                    JSON.toJSONString(detail), now);
        }
    }

    /**
     * 成员清单变更差异。新增/移除使用 {@code role}，角色变更使用 {@code fromRole} 与 {@code toRole}。
     *
     * @param userId   成员用户ID
     * @param action   事件动作（MEMBER_ADDED/MEMBER_REMOVED/MEMBER_ROLE_CHANGED）
     * @param role     新增或移除后的角色
     * @param fromRole 角色变更前角色
     * @param toRole   角色变更后角色
     */
    public record MemberChange(String userId, DeliveryEventAction action, String role, String fromRole,
            String toRole) {

        /**
         * 新增成员差异。
         *
         * @param userId 成员用户ID
         * @param role   新增角色
         * @return 成员差异
         */
        public static MemberChange added(String userId, String role) {
            return new MemberChange(userId, DeliveryEventAction.MEMBER_ADDED, role, null, null);
        }

        /**
         * 移除成员差异。
         *
         * @param userId 成员用户ID
         * @param role   被移除前的角色
         * @return 成员差异
         */
        public static MemberChange removed(String userId, String role) {
            return new MemberChange(userId, DeliveryEventAction.MEMBER_REMOVED, role, null, null);
        }

        /**
         * 角色变更差异。
         *
         * @param userId   成员用户ID
         * @param fromRole 变更前角色
         * @param toRole   变更后角色
         * @return 成员差异
         */
        public static MemberChange roleChanged(String userId, String fromRole, String toRole) {
            return new MemberChange(userId, DeliveryEventAction.MEMBER_ROLE_CHANGED, null, fromRole, toRole);
        }
    }
}

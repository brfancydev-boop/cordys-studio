package cn.cordys.crm.delivery.constants;

/**
 * 交付事件动作（{@code delivery_event.action}）。与需求 §6.3 保持一致，成功事件与业务写在同事务提交。
 */
public enum DeliveryEventAction {
    /**
     * 创建项目
     */
    PROJECT_CREATED,
    /**
     * 新增项目成员
     */
    MEMBER_ADDED,
    /**
     * 移除项目成员
     */
    MEMBER_REMOVED,
    /**
     * 变更项目成员角色
     */
    MEMBER_ROLE_CHANGED,
    /**
     * 新增里程碑
     */
    MILESTONE_CREATED,
    /**
     * 编辑里程碑（仅首次提交前）
     */
    MILESTONE_UPDATED,
    /**
     * 提交或重交版本
     */
    REVISION_SUBMITTED,
    /**
     * 退回版本
     */
    DECISION_REJECTED,
    /**
     * 通过版本
     */
    DECISION_APPROVED,
    /**
     * 归档项目
     */
    PROJECT_ARCHIVED
}

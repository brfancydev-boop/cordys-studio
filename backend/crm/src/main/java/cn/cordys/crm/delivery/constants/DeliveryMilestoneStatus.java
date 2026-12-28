package cn.cordys.crm.delivery.constants;

/**
 * 交付里程碑状态。
 */
public enum DeliveryMilestoneStatus {
    /**
     * 待提交，可编辑标题与验收标准
     */
    OPEN,
    /**
     * 待内部验收，存在当前待审版本
     */
    IN_REVIEW,
    /**
     * 已退回，等待交付成员重新提交
     */
    CHANGES_REQUESTED,
    /**
     * 已通过，只读且不再接受新版本或改判
     */
    ACCEPTED
}

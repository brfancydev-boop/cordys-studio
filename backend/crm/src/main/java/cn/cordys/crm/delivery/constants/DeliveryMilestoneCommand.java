package cn.cordys.crm.delivery.constants;

/**
 * 推动里程碑状态迁移的命令。
 */
public enum DeliveryMilestoneCommand {
    /**
     * 提交或重交版本：{@code OPEN/CHANGES_REQUESTED → IN_REVIEW}
     */
    SUBMIT,
    /**
     * 退回当前待审版本：{@code IN_REVIEW → CHANGES_REQUESTED}
     */
    REJECT,
    /**
     * 通过当前待审版本：{@code IN_REVIEW → ACCEPTED}
     */
    APPROVE
}

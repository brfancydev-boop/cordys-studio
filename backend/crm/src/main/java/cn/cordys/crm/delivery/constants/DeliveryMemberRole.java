package cn.cordys.crm.delivery.constants;

/**
 * 项目成员角色。负责人单独存放在 {@code delivery_project.owner_id}，不在成员表中，也不能作为成员角色。
 */
public enum DeliveryMemberRole {
    /**
     * 交付成员，可提交版本
     */
    DELIVERER,
    /**
     * 验收人，可通过或退回当前待审版本
     */
    REVIEWER
}

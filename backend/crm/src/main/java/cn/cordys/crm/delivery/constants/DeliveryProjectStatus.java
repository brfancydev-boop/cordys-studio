package cn.cordys.crm.delivery.constants;

/**
 * 交付项目状态。状态只由业务命令推动，请求体不能直接修改。
 */
public enum DeliveryProjectStatus {
    /**
     * 进行中，允许成员配置、里程碑维护、提交与验收
     */
    ACTIVE,
    /**
     * 已归档，只读且不再接受任何写操作
     */
    ARCHIVED
}

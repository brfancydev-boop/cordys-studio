package cn.cordys.crm.delivery.constants;

/**
 * 交付模块固定限额。与数据库列长度保持一致，服务层在写库前据此校验并给出可读错误。
 */
public final class DeliveryConstants {

    /**
     * 项目名称最大长度，对应 {@code delivery_project.name VARCHAR(100)}
     */
    public static final int PROJECT_NAME_MAX_LENGTH = 100;

    /**
     * 里程碑标题最大长度，对应 {@code delivery_milestone.title VARCHAR(100)}
     */
    public static final int MILESTONE_TITLE_MAX_LENGTH = 100;

    /**
     * 验收标准最大长度，超出时返回参数错误
     */
    public static final int MILESTONE_CRITERIA_MAX_LENGTH = 2000;

    private DeliveryConstants() {
    }
}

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

    /**
     * 版本提交说明最大长度，对应 {@code delivery_revision.summary VARCHAR(1000)}
     */
    public static final int REVISION_SUMMARY_MAX_LENGTH = 1000;

    /**
     * 验收决定原因最大长度，对应 {@code delivery_decision.reason VARCHAR(500)}
     */
    public static final int DECISION_REASON_MAX_LENGTH = 500;

    /**
     * 单个版本允许的最大附件数量
     */
    public static final int MAX_FILES_PER_REVISION = 5;

    /**
     * 临时文件ID最大长度，对应 {@code delivery_revision_file.source_temp_id VARCHAR(32)}
     */
    public static final int TEMP_FILE_ID_MAX_LENGTH = 32;

    /**
     * 单个交付版本附件的最大字节数（20MB）
     */
    public static final long MAX_FILE_SIZE_BYTES = 20L * 1024 * 1024;

    /**
     * 单个版本全部附件的最大合计字节数（40MB）
     */
    public static final long MAX_TOTAL_FILE_SIZE_BYTES = 40L * 1024 * 1024;

    /**
     * 请求号最小长度（{@code delivery_receipt.request_id}，仅允许字母、数字、下划线与连字符）
     */
    public static final int REQUEST_ID_MIN_LENGTH = 8;

    /**
     * 请求号最大长度
     */
    public static final int REQUEST_ID_MAX_LENGTH = 64;

    private DeliveryConstants() {
    }
}

package cn.cordys.crm.delivery.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 创建交付项目请求。负责人与组织只取会话上下文，不接受请求体指定。
 */
@Data
public class DeliveryProjectAddRequest {

    @Schema(description = "客户ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String customerId;

    @Schema(description = "项目名称（去空白后 1-100 字符）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;
}

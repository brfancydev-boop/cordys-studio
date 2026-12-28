package cn.cordys.crm.delivery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 创建交付项目响应。
 */
@Data
public class DeliveryProjectAddResponse {

    @Schema(description = "项目ID")
    private String id;

    @Schema(description = "客户ID")
    private String customerId;

    @Schema(description = "项目名称")
    private String name;

    @Schema(description = "负责人ID")
    private String ownerId;

    @Schema(description = "项目状态")
    private String status;

    @Schema(description = "并发锁版本")
    private Integer lockVersion;
}

package cn.cordys.crm.delivery.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 成员清单中的单个用户与角色。
 */
@Data
public class DeliveryMemberItemRequest {

    @Schema(description = "用户ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String userId;

    @Schema(description = "项目角色：DELIVERER/REVIEWER", requiredMode = Schema.RequiredMode.REQUIRED)
    private String role;
}

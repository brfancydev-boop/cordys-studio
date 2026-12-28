package cn.cordys.crm.delivery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 项目成员展示数据。
 */
@Data
public class DeliveryMemberResponse {

    @Schema(description = "用户ID")
    private String userId;

    @Schema(description = "用户名称")
    private String userName;

    @Schema(description = "项目角色")
    private String role;
}

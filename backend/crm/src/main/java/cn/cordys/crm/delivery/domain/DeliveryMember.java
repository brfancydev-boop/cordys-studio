package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付项目成员。负责人不在此表；同一用户在同一项目仅一行。
 */
@Data
@Table(name = "delivery_member")
public class DeliveryMember extends BaseModel {

    @Schema(description = "项目ID")
    private String projectId;

    @Schema(description = "用户ID")
    private String userId;

    @Schema(description = "项目角色（DELIVERER/REVIEWER）")
    private String role;

    @Schema(description = "组织ID")
    private String organizationId;
}

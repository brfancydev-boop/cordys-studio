package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付事件。成功事件与业务写在同一事务提交，用于项目时间线与审计。
 */
@Data
@Table(name = "delivery_event")
public class DeliveryEvent extends BaseModel {

    @Schema(description = "项目ID")
    private String projectId;

    @Schema(description = "里程碑ID")
    private String milestoneId;

    @Schema(description = "版本ID")
    private String revisionId;

    @Schema(description = "操作人ID")
    private String actorId;

    @Schema(description = "事件动作")
    private String action;

    @Schema(description = "变更前状态")
    private String beforeState;

    @Schema(description = "变更后状态")
    private String afterState;

    @Schema(description = "客户端请求号")
    private String requestId;

    @Schema(description = "JSON 摘要")
    private String detail;

    @Schema(description = "组织ID")
    private String organizationId;
}

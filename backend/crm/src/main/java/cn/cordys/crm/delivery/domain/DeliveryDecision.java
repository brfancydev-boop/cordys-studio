package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付验收决定。一个版本最多一个决定，写入即事实，不提供修改或撤销。
 */
@Data
@Table(name = "delivery_decision")
public class DeliveryDecision extends BaseModel {

    @Schema(description = "版本ID")
    private String revisionId;

    @Schema(description = "验收结果（APPROVE/REJECT）")
    private String result;

    @Schema(description = "退回原因或通过备注")
    private String reason;

    @Schema(description = "验收人ID")
    private String reviewerId;

    @Schema(description = "决定时间（毫秒时间戳）")
    private Long decidedAt;

    @Schema(description = "组织ID")
    private String organizationId;
}

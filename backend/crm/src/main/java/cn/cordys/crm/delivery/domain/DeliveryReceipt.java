package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付请求回执。按组织、操作人、命令与请求号唯一，只保存载荷哈希与结果引用。
 */
@Data
@Table(name = "delivery_receipt")
public class DeliveryReceipt extends BaseModel {

    @Schema(description = "操作人ID")
    private String actorId;

    @Schema(description = "命令（SUBMIT_REVISION/ADD_DECISION）")
    private String command;

    @Schema(description = "客户端请求号")
    private String requestId;

    @Schema(description = "规范化载荷SHA-256")
    private String payloadHash;

    @Schema(description = "结果引用（提交=版本ID，验收=决定ID）")
    private String resultRef;

    @Schema(description = "组织ID")
    private String organizationId;
}

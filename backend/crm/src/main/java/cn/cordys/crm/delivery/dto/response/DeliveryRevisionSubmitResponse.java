package cn.cordys.crm.delivery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 提交版本响应。首次提交返回版本、状态与附件；同请求重放只返回不可变事实并标记 {@code replayed=true}。
 */
@Data
public class DeliveryRevisionSubmitResponse {

    @Schema(description = "版本ID")
    private String revisionId;

    @Schema(description = "里程碑ID")
    private String milestoneId;

    @Schema(description = "版本序号（V1、V2…）")
    private Integer revisionNo;

    @Schema(description = "里程碑提交后的状态；重放时为空")
    private String status;

    @Schema(description = "里程碑提交后的锁版本；重放时为空")
    private Integer lockVersion;

    @Schema(description = "提交时间（毫秒时间戳）")
    private Long submittedAt;

    @Schema(description = "版本附件元数据；重放时为空")
    private List<DeliveryRevisionFileResponse> files;

    @Schema(description = "是否为同请求重放")
    private Boolean replayed;
}

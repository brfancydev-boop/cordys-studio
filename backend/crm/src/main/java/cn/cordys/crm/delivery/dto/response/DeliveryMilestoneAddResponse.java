package cn.cordys.crm.delivery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 新增里程碑响应。
 */
@Data
public class DeliveryMilestoneAddResponse {

    @Schema(description = "里程碑ID")
    private String id;

    @Schema(description = "项目ID")
    private String projectId;

    @Schema(description = "里程碑标题")
    private String title;

    @Schema(description = "验收标准")
    private String criteria;

    @Schema(description = "状态，新增后固定为 OPEN")
    private String status;

    @Schema(description = "已生成的最高版本序号，新增时为 0")
    private Integer revisionNo;

    @Schema(description = "并发锁版本，新增时为 0")
    private Integer lockVersion;
}

package cn.cordys.crm.delivery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 客户详情「项目交付」标签的列表行。负责人名称由服务层批量补齐。
 */
@Data
public class DeliveryProjectListResponse {

    @Schema(description = "项目ID")
    private String id;

    @Schema(description = "项目名称")
    private String name;

    @Schema(description = "负责人ID")
    private String ownerId;

    @Schema(description = "负责人名称")
    private String ownerName;

    @Schema(description = "项目状态")
    private String status;

    @Schema(description = "里程碑总数")
    private long milestoneTotal;

    @Schema(description = "已通过里程碑数")
    private long acceptedCount;

    @Schema(description = "更新时间（毫秒时间戳）")
    private Long updateTime;
}

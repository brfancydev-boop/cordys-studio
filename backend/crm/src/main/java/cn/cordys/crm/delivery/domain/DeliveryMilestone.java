package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付里程碑。版本相关列在 W03 阶段保持空值，接入版本表后由提交/验收命令写入。
 */
@Data
@Table(name = "delivery_milestone")
public class DeliveryMilestone extends BaseModel {

    @Schema(description = "所属项目ID")
    private String projectId;

    @Schema(description = "里程碑标题")
    private String title;

    @Schema(description = "验收标准")
    private String criteria;

    @Schema(description = "状态（OPEN/IN_REVIEW/CHANGES_REQUESTED/ACCEPTED）")
    private String status;

    @Schema(description = "当前待审版本ID")
    private String currentRevisionId;

    @Schema(description = "已通过版本ID")
    private String acceptedRevisionId;

    @Schema(description = "已生成的最高版本序号")
    private Integer revisionNo;

    @Schema(description = "并发锁版本")
    private Integer lockVersion;

    @Schema(description = "组织ID")
    private String organizationId;
}

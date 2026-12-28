package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付版本。首次提交时冻结验收标准快照，版本行创建后不再更新。
 */
@Data
@Table(name = "delivery_revision")
public class DeliveryRevision extends BaseModel {

    @Schema(description = "里程碑ID")
    private String milestoneId;

    @Schema(description = "版本序号（V1、V2…）")
    private Integer revisionNo;

    @Schema(description = "提交说明")
    private String summary;

    @Schema(description = "首次提交冻结的验收标准快照")
    private String criteriaSnapshot;

    @Schema(description = "提交人ID")
    private String submittedBy;

    @Schema(description = "提交时间（毫秒时间戳）")
    private Long submittedAt;

    @Schema(description = "组织ID")
    private String organizationId;
}

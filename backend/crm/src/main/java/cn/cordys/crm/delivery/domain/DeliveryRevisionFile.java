package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付版本附件。每个版本拥有独立正式附件，记录来源临时文件与文件哈希用于核对。
 */
@Data
@Table(name = "delivery_revision_file")
public class DeliveryRevisionFile extends BaseModel {

    @Schema(description = "版本ID")
    private String revisionId;

    @Schema(description = "正式附件ID（sys_attachment.id）")
    private String attachmentId;

    @Schema(description = "来源临时文件ID")
    private String sourceTempId;

    @Schema(description = "文件名")
    private String fileName;

    @Schema(description = "文件大小（字节）")
    private Long size;

    @Schema(description = "文件SHA-256")
    private String sha256;

    @Schema(description = "组织ID")
    private String organizationId;
}

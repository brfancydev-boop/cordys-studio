package cn.cordys.crm.delivery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 版本附件元数据响应。
 */
@Data
public class DeliveryRevisionFileResponse {

    @Schema(description = "正式附件ID")
    private String attachmentId;

    @Schema(description = "文件名")
    private String fileName;

    @Schema(description = "文件大小（字节）")
    private Long size;

    @Schema(description = "文件SHA-256")
    private String sha256;
}

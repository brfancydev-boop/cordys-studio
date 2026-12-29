package cn.cordys.crm.delivery.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 提交版本请求。提交说明与临时文件由客户端提供，操作人与组织只取会话上下文。
 */
@Data
public class DeliveryRevisionSubmitRequest {

    @Schema(description = "里程碑ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String milestoneId;

    @Schema(description = "里程碑当前锁版本（expectedVersion）", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer expectedVersion;

    @Schema(description = "提交说明（去空白后 1-1000 字符）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String summary;

    @Schema(description = "本次新上传的临时文件ID清单，1-5 个且不能重复", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<String> tempFileIds;

    @Schema(description = "客户端请求号（8-64 位字母、数字、下划线或连字符）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String requestId;
}

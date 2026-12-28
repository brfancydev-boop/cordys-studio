package cn.cordys.crm.delivery.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 新增里程碑请求。初始状态与版本号由服务端固定写入。
 */
@Data
public class DeliveryMilestoneAddRequest {

    @Schema(description = "项目ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String projectId;

    @Schema(description = "里程碑标题（去空白后 1-100 字符）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Schema(description = "验收标准（去空白后 1-2000 字符）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String criteria;
}

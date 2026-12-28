package cn.cordys.crm.delivery.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 全量替换项目成员请求。清单不含负责人，负责人不能被加入或移除。
 */
@Data
public class DeliveryMemberSaveRequest {

    @Schema(description = "项目ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String projectId;

    @Schema(description = "项目当前锁版本", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer expectedVersion;

    @Schema(description = "成员清单（全量替换）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<DeliveryMemberItemRequest> members;
}

package cn.cordys.crm.delivery.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 成员全量替换结果，返回替换后的项目锁版本与成员清单。
 */
@Data
public class DeliveryMemberSaveResponse {

    @Schema(description = "项目ID")
    private String projectId;

    @Schema(description = "替换后的项目锁版本")
    private Integer lockVersion;

    @Schema(description = "替换后的成员清单")
    private List<DeliveryMemberResponse> members;
}

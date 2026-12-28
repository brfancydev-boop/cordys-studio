package cn.cordys.crm.delivery.dto.request;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 按客户查询当前用户可见的交付项目。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DeliveryProjectPageRequest extends BasePageRequest {

    @Schema(description = "客户ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String customerId;

    @Schema(description = "项目名称关键字")
    private String keyword;
}

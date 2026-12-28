package cn.cordys.crm.delivery.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 交付项目。负责人唯一且由创建时的会话用户绑定，不随成员清单变化。
 */
@Data
@Table(name = "delivery_project")
public class DeliveryProject extends BaseModel {

    @Schema(description = "客户ID")
    private String customerId;

    @Schema(description = "项目名称")
    private String name;

    @Schema(description = "负责人ID")
    private String ownerId;

    @Schema(description = "项目状态（ACTIVE/ARCHIVED）")
    private String status;

    @Schema(description = "并发锁版本")
    private Integer lockVersion;

    @Schema(description = "组织ID")
    private String organizationId;
}

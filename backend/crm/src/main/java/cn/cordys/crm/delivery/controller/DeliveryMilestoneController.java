package cn.cordys.crm.delivery.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.delivery.dto.request.DeliveryMilestoneAddRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryMilestoneAddResponse;
import cn.cordys.crm.delivery.service.DeliveryMilestoneService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 交付里程碑接口。
 */
@Tag(name = "交付里程碑")
@RestController
@RequestMapping("/delivery/milestone")
public class DeliveryMilestoneController {

    @Resource
    private DeliveryMilestoneService deliveryMilestoneService;

    @PostMapping("/add")
    @CsPermission(PermissionConstants.DELIVERY_UPDATE)
    @Operation(summary = "新增交付里程碑")
    public DeliveryMilestoneAddResponse add(@Validated @RequestBody DeliveryMilestoneAddRequest request) {
        return deliveryMilestoneService.addMilestone(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }
}

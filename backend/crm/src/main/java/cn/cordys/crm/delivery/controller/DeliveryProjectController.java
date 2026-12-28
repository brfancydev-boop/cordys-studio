package cn.cordys.crm.delivery.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.delivery.dto.request.DeliveryMemberSaveRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryProjectAddRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryProjectPageRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryMemberSaveResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectAddResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectListResponse;
import cn.cordys.crm.delivery.service.DeliveryProjectService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 交付项目接口。操作人与组织只取会话上下文，业务授权与事务在服务层完成。
 */
@Tag(name = "交付项目")
@RestController
@RequestMapping("/delivery/project")
public class DeliveryProjectController {

    @Resource
    private DeliveryProjectService deliveryProjectService;

    @PostMapping("/page")
    @CsPermission(PermissionConstants.DELIVERY_READ)
    @Operation(summary = "按客户查询交付项目")
    public Pager<List<DeliveryProjectListResponse>> page(@Validated @RequestBody DeliveryProjectPageRequest request) {
        return deliveryProjectService.pageProjects(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/add")
    @CsPermission(PermissionConstants.DELIVERY_ADD)
    @Operation(summary = "创建交付项目")
    public DeliveryProjectAddResponse add(@Validated @RequestBody DeliveryProjectAddRequest request) {
        return deliveryProjectService.addProject(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/members")
    @CsPermission(PermissionConstants.DELIVERY_UPDATE)
    @Operation(summary = "全量替换交付项目成员")
    public DeliveryMemberSaveResponse saveMembers(@Validated @RequestBody DeliveryMemberSaveRequest request) {
        return deliveryProjectService.saveMembers(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }
}

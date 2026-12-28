package cn.cordys.crm.delivery.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.mapper.ExtDeliveryMemberMapper;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeliveryAccessServiceTest {

    private final DeliveryAccessService service = new DeliveryAccessService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<Customer> customerMapper = mock(BaseMapper.class);
    private final ResourcePermissionService resourcePermissionService = mock(ResourcePermissionService.class);
    private final DataScopeService dataScopeService = mock(DataScopeService.class);
    private final CustomerCollaborationService customerCollaborationService = mock(CustomerCollaborationService.class);
    private final ExtDeliveryMemberMapper extMemberMapper = mock(ExtDeliveryMemberMapper.class);
    private MockedStatic<Translator> translator;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "customerMapper", customerMapper);
        ReflectionTestUtils.setField(service, "resourcePermissionService", resourcePermissionService);
        ReflectionTestUtils.setField(service, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(service, "customerCollaborationService", customerCollaborationService);
        ReflectionTestUtils.setField(service, "extDeliveryMemberMapper", extMemberMapper);
        translator = mockStatic(Translator.class);
        translator.when(() -> Translator.get(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        translator.close();
    }

    @Test
    void requireReadableCustomerRejectsMissingOrCrossOrganizationCustomerAsInvisible() {
        when(customerMapper.selectByPrimaryKey("missing")).thenReturn(null);
        Customer foreign = customer("cust-foreign", "other-org");
        when(customerMapper.selectByPrimaryKey("cust-foreign")).thenReturn(foreign);

        assertError(() -> service.requireReadableCustomer("missing", "org", "user"),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
        assertError(() -> service.requireReadableCustomer("cust-foreign", "org", "user"),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
        verify(resourcePermissionService, never()).checkResourcePermission(any(), any(), any(), any(), any());
    }

    @Test
    void requireReadableCustomerReusesUpstreamReadCheckAndHidesPermissionDetails() {
        Customer customer = customer("cust-1", "org");
        when(customerMapper.selectByPrimaryKey("cust-1")).thenReturn(customer);
        doThrow(new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR))
                .when(resourcePermissionService).checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                        "cust-1", FormKey.CUSTOMER.getKey(), "user", "org");

        assertError(() -> service.requireReadableCustomer("cust-1", "org", "user"),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
    }

    @Test
    void requireReadableCustomerReturnsCustomerWhenUpstreamAllows() {
        Customer customer = customer("cust-1", "org");
        when(customerMapper.selectByPrimaryKey("cust-1")).thenReturn(customer);

        assertSame(customer, service.requireReadableCustomer("cust-1", "org", "user"));
        verify(resourcePermissionService).checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                "cust-1", FormKey.CUSTOMER.getKey(), "user", "org");
    }

    @Test
    void requireCreatableCustomerRejectsPublicPoolCustomer() {
        Customer customer = customer("cust-1", "org");
        customer.setInSharedPool(true);
        when(customerMapper.selectByPrimaryKey("cust-1")).thenReturn(customer);

        assertError(() -> service.requireCreatableCustomer("cust-1", "org", "user"),
                CrmHttpResultCode.FORBIDDEN, "delivery.customer.in_pool");
    }

    @Test
    void requireOwnerWriteAccessHidesProjectFromNonMember() {
        DeliveryProject project = project("owner");
        when(extMemberMapper.countMember("org", "proj-1", "stranger")).thenReturn(0);

        assertError(() -> service.requireOwnerWriteAccess(project, "stranger", "org"),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
        verify(customerMapper, never()).selectByPrimaryKey(anyString());
    }

    @Test
    void requireOwnerWriteAccessRejectsNonOwnerMemberWithActionForbidden() {
        DeliveryProject project = project("owner");
        when(extMemberMapper.countMember("org", "proj-1", "member")).thenReturn(1);
        when(customerMapper.selectByPrimaryKey("cust-1")).thenReturn(customer("cust-1", "org"));

        assertError(() -> service.requireOwnerWriteAccess(project, "member", "org"),
                CrmHttpResultCode.FORBIDDEN, "delivery.action.forbidden");
    }

    @Test
    void requireOwnerWriteAccessAllowsOwnerOnlyWhenCustomerIsReadable() {
        DeliveryProject project = project("owner");
        when(customerMapper.selectByPrimaryKey("cust-1")).thenReturn(customer("cust-1", "org"));

        Customer customer = service.requireOwnerWriteAccess(project, "owner", "org");
        assertEquals("cust-1", customer.getId());
        verify(extMemberMapper, never()).countMember(anyString(), anyString(), anyString());
    }

    @Test
    void requireOwnerWriteAccessRejectsOwnerWhenCustomerBecomesUnreadable() {
        DeliveryProject project = project("owner");
        when(customerMapper.selectByPrimaryKey("cust-1")).thenReturn(customer("cust-1", "org"));
        doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(resourcePermissionService)
                .checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ, "cust-1",
                        FormKey.CUSTOMER.getKey(), "owner", "org");

        assertError(() -> service.requireOwnerWriteAccess(project, "owner", "org"),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
    }

    @Test
    void requireProjectActiveRejectsArchivedProjectWithConflict() {
        DeliveryProject project = project("owner");
        project.setStatus(DeliveryProjectStatus.ARCHIVED.name());

        assertError(() -> service.requireProjectActive(project),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.project_closed");
    }

    @Test
    void isCustomerReadableForUserAcceptsAdminDataScopeOrCollaboration() {
        Customer customer = customer("cust-1", "org");
        customer.setOwner("owner");

        assertTrue(service.isCustomerReadableForUser(customer, "admin", "org"));

        when(dataScopeService.hasDataPermission("scoped", "org", "owner",
                PermissionConstants.CUSTOMER_MANAGEMENT_READ)).thenReturn(true);
        assertTrue(service.isCustomerReadableForUser(customer, "scoped", "org"));
        assertFalse(service.isCustomerReadableForUser(customer, "outsider", "org"));

        when(customerCollaborationService.hasCollaboration("collaborator", "cust-1")).thenReturn(true);
        assertTrue(service.isCustomerReadableForUser(customer, "collaborator", "org"));
    }

    @Test
    void membershipHelpersUseOrganizationAndMemberRows() {
        when(dataScopeService.getOrganizationUser("org-user", "org")).thenReturn(new OrganizationUser());
        assertTrue(service.isOrganizationUser("org-user", "org"));
        assertFalse(service.isOrganizationUser("stranger", "org"));

        when(extMemberMapper.countMember("org", "proj-1", "member")).thenReturn(1);
        assertTrue(service.isProjectMember("org", "proj-1", "member"));
        assertFalse(service.isProjectMember("org", "proj-1", "stranger"));
    }

    private void assertError(org.junit.jupiter.api.function.Executable executable, CrmHttpResultCode code,
            String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(code, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }

    private Customer customer(String id, String orgId) {
        Customer customer = new Customer();
        customer.setId(id);
        customer.setOrganizationId(orgId);
        customer.setOwner("owner");
        customer.setInSharedPool(false);
        return customer;
    }

    private DeliveryProject project(String ownerId) {
        DeliveryProject project = new DeliveryProject();
        project.setId("proj-1");
        project.setCustomerId("cust-1");
        project.setOwnerId(ownerId);
        project.setStatus(DeliveryProjectStatus.ACTIVE.name());
        project.setLockVersion(0);
        project.setOrganizationId("org");
        return project;
    }
}

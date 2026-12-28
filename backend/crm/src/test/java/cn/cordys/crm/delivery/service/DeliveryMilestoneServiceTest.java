package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.dto.request.DeliveryMilestoneAddRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryMilestoneAddResponse;
import cn.cordys.crm.delivery.mapper.ExtDeliveryProjectMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeliveryMilestoneServiceTest {

    private final DeliveryMilestoneService service = new DeliveryMilestoneService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryMilestone> milestoneMapper = mock(BaseMapper.class);
    private final ExtDeliveryProjectMapper extProjectMapper = mock(ExtDeliveryProjectMapper.class);
    private final DeliveryAccessService accessService = mock(DeliveryAccessService.class);
    private final DeliveryEventService eventService = mock(DeliveryEventService.class);
    private MockedStatic<Translator> translator;
    private MockedStatic<IDGenerator> idGenerator;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "milestoneMapper", milestoneMapper);
        ReflectionTestUtils.setField(service, "extProjectMapper", extProjectMapper);
        ReflectionTestUtils.setField(service, "accessService", accessService);
        ReflectionTestUtils.setField(service, "eventService", eventService);
        translator = mockStatic(Translator.class);
        translator.when(() -> Translator.get(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        idGenerator = mockStatic(IDGenerator.class);
    }

    @AfterEach
    void tearDown() {
        idGenerator.close();
        translator.close();
    }

    @Test
    void addMilestoneLocksProjectAndInitializesOpenState() {
        DeliveryProject project = project();
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        when(IDGenerator.nextStr()).thenReturn("ms-1");
        DeliveryMilestoneAddRequest request = request("  招新海报 V1  ", "  日期与报名页一致\n二维码可读  ");

        DeliveryMilestoneAddResponse response = service.addMilestone(request, "owner", "org");

        assertEquals("ms-1", response.getId());
        assertEquals("proj-1", response.getProjectId());
        assertEquals("招新海报 V1", response.getTitle());
        assertEquals("日期与报名页一致\n二维码可读", response.getCriteria());
        assertEquals(DeliveryMilestoneStatus.OPEN.name(), response.getStatus());
        assertEquals(0, response.getRevisionNo());
        assertEquals(0, response.getLockVersion());

        ArgumentCaptor<DeliveryMilestone> captor = ArgumentCaptor.forClass(DeliveryMilestone.class);
        verify(milestoneMapper).insert(captor.capture());
        DeliveryMilestone saved = captor.getValue();
        assertEquals("ms-1", saved.getId());
        assertEquals("proj-1", saved.getProjectId());
        assertEquals("招新海报 V1", saved.getTitle());
        assertEquals("日期与报名页一致\n二维码可读", saved.getCriteria());
        assertEquals(DeliveryMilestoneStatus.OPEN.name(), saved.getStatus());
        assertNull(saved.getCurrentRevisionId());
        assertNull(saved.getAcceptedRevisionId());
        assertEquals(0, saved.getRevisionNo());
        assertEquals(0, saved.getLockVersion());
        assertEquals("org", saved.getOrganizationId());
        assertEquals("owner", saved.getCreateUser());
        assertEquals("owner", saved.getUpdateUser());
        assertNotNull(saved.getCreateTime());
        assertEquals(saved.getCreateTime(), saved.getUpdateTime());
        verify(eventService).recordMilestoneCreated("org", "proj-1", "ms-1", "owner", saved.getCreateTime());
    }

    @Test
    void addMilestoneRejectsBlankTitleAndCriteriaBeforeLocking() {
        assertError(() -> service.addMilestone(request("   ", "日期一致"), "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.milestone_title_required");
        assertError(() -> service.addMilestone(request("招新海报", "   "), "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.criteria_required");
        assertError(() -> service.addMilestone(request("x".repeat(101), "日期一致"), "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.milestone_title_too_long");
        assertError(() -> service.addMilestone(request("招新海报", "x".repeat(2001)), "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.criteria_too_long");
        verifyNoInteractions(extProjectMapper, accessService, milestoneMapper, eventService);
    }

    @Test
    void addMilestoneRequiresProjectId() {
        DeliveryMilestoneAddRequest request = request("招新海报", "日期一致");
        request.setProjectId(" ");

        assertError(() -> service.addMilestone(request, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.project_required");
        verifyNoInteractions(extProjectMapper, accessService, milestoneMapper, eventService);
    }

    @Test
    void addMilestoneRejectsArchivedProjectWithoutInserting() {
        DeliveryProject project = project();
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        GenericException closed = DeliveryErrors.conflict("delivery.conflict.project_closed");
        doThrow(closed).when(accessService).requireProjectActive(project);

        assertError(() -> service.addMilestone(request("招新海报", "日期一致"), "owner", "org"),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.project_closed");
        verify(milestoneMapper, never()).insert(any(DeliveryMilestone.class));
        verifyNoInteractions(eventService);
    }

    @Test
    void addMilestoneDoesNotTouchMilestoneTableWhenProjectIsNotVisible() {
        when(extProjectMapper.selectForUpdate("missing", "org")).thenReturn(null);
        GenericException invisible = DeliveryErrors.resourceInvisible();
        when(accessService.requireOwnerWriteAccess(null, "owner", "org")).thenThrow(invisible);
        DeliveryMilestoneAddRequest request = request("招新海报", "日期一致");
        request.setProjectId("missing");

        assertError(() -> service.addMilestone(request, "owner", "org"),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
        verifyNoInteractions(milestoneMapper, eventService);
    }

    private void assertError(org.junit.jupiter.api.function.Executable executable, CrmHttpResultCode code,
            String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(code, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }

    private DeliveryMilestoneAddRequest request(String title, String criteria) {
        DeliveryMilestoneAddRequest request = new DeliveryMilestoneAddRequest();
        request.setProjectId("proj-1");
        request.setTitle(title);
        request.setCriteria(criteria);
        return request;
    }

    private DeliveryProject project() {
        DeliveryProject project = new DeliveryProject();
        project.setId("proj-1");
        project.setCustomerId("cust-1");
        project.setOwnerId("owner");
        project.setStatus(DeliveryProjectStatus.ACTIVE.name());
        project.setLockVersion(0);
        project.setOrganizationId("org");
        return project;
    }

    private Customer customer() {
        Customer customer = new Customer();
        customer.setId("cust-1");
        customer.setOrganizationId("org");
        customer.setOwner("owner");
        customer.setInSharedPool(false);
        return customer;
    }
}

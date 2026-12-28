package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.UserQueryService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryMember;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.dto.request.DeliveryMemberItemRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryMemberSaveRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryProjectAddRequest;
import cn.cordys.crm.delivery.dto.request.DeliveryProjectPageRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryMemberSaveResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectAddResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectListResponse;
import cn.cordys.crm.delivery.mapper.ExtDeliveryMemberMapper;
import cn.cordys.crm.delivery.mapper.ExtDeliveryProjectMapper;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeliveryProjectServiceTest {

    private final DeliveryProjectService service = new DeliveryProjectService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryProject> projectMapper = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryMember> memberMapper = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryMilestone> milestoneMapper = mock(BaseMapper.class);
    private final ExtDeliveryProjectMapper extProjectMapper = mock(ExtDeliveryProjectMapper.class);
    private final ExtDeliveryMemberMapper extMemberMapper = mock(ExtDeliveryMemberMapper.class);
    private final DeliveryAccessService accessService = mock(DeliveryAccessService.class);
    private final DeliveryEventService eventService = mock(DeliveryEventService.class);
    private final UserQueryService userQueryService = mock(UserQueryService.class);
    private MockedStatic<Translator> translator;
    private MockedStatic<IDGenerator> idGenerator;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "projectMapper", projectMapper);
        ReflectionTestUtils.setField(service, "memberMapper", memberMapper);
        ReflectionTestUtils.setField(service, "milestoneMapper", milestoneMapper);
        ReflectionTestUtils.setField(service, "extProjectMapper", extProjectMapper);
        ReflectionTestUtils.setField(service, "extMemberMapper", extMemberMapper);
        ReflectionTestUtils.setField(service, "accessService", accessService);
        ReflectionTestUtils.setField(service, "eventService", eventService);
        ReflectionTestUtils.setField(service, "userQueryService", userQueryService);
        translator = mockStatic(Translator.class);
        translator.when(() -> Translator.get(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        idGenerator = mockStatic(IDGenerator.class);
    }

    @AfterEach
    void tearDown() {
        idGenerator.close();
        translator.close();
        PageHelper.clearPage();
    }

    @Test
    void addProjectBindsSessionUserAsOwnerAndIgnoresClientSuppliedIdentity() {
        Customer customer = customer();
        when(accessService.requireCreatableCustomer("cust-1", "org", "creator")).thenReturn(customer);
        when(IDGenerator.nextStr()).thenReturn("proj-1");
        DeliveryProjectAddRequest request = new DeliveryProjectAddRequest();
        request.setCustomerId("cust-1");
        request.setName("  招新海报  ");

        DeliveryProjectAddResponse response = service.addProject(request, "creator", "org");

        assertEquals("proj-1", response.getId());
        assertEquals("cust-1", response.getCustomerId());
        assertEquals("招新海报", response.getName());
        assertEquals("creator", response.getOwnerId());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), response.getStatus());
        assertEquals(0, response.getLockVersion());

        ArgumentCaptor<DeliveryProject> captor = ArgumentCaptor.forClass(DeliveryProject.class);
        verify(projectMapper).insert(captor.capture());
        DeliveryProject saved = captor.getValue();
        assertEquals("proj-1", saved.getId());
        assertEquals("creator", saved.getOwnerId());
        assertEquals("creator", saved.getCreateUser());
        assertEquals("creator", saved.getUpdateUser());
        assertEquals("org", saved.getOrganizationId());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), saved.getStatus());
        assertEquals(0, saved.getLockVersion());
        assertNotNull(saved.getCreateTime());
        assertEquals(saved.getCreateTime(), saved.getUpdateTime());
        verify(eventService).recordProjectCreated("org", "proj-1", "creator", saved.getCreateTime());
    }

    @Test
    void addProjectRejectsBlankNameBeforeAnyDatabaseAccess() {
        DeliveryProjectAddRequest request = new DeliveryProjectAddRequest();
        request.setCustomerId("cust-1");
        request.setName("   ");

        assertError(() -> service.addProject(request, "creator", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.project_name_required");
        verifyNoInteractions(accessService, projectMapper, eventService);
    }

    @Test
    void addProjectRejectsNameOverLimit() {
        DeliveryProjectAddRequest request = new DeliveryProjectAddRequest();
        request.setCustomerId("cust-1");
        request.setName("x".repeat(101));

        assertError(() -> service.addProject(request, "creator", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.project_name_too_long");
        verifyNoInteractions(accessService, projectMapper, eventService);
    }

    @Test
    void addProjectRequiresCustomer() {
        DeliveryProjectAddRequest request = new DeliveryProjectAddRequest();
        request.setName("招新海报");

        assertError(() -> service.addProject(request, "creator", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.customer_required");
        verifyNoInteractions(accessService, projectMapper, eventService);
    }

    @Test
    void pageProjectsRejectsBlankCustomer() {
        DeliveryProjectPageRequest request = new DeliveryProjectPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setCustomerId(" ");

        assertError(() -> service.pageProjects(request, "user", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.customer_required");
        verifyNoInteractions(accessService, extProjectMapper);
    }

    @Test
    void pageProjectsChecksCustomerReadabilityFirst() {
        DeliveryProjectPageRequest request = new DeliveryProjectPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setCustomerId("cust-1");
        GenericException invisible = DeliveryErrors.resourceInvisible();
        when(accessService.requireReadableCustomer("cust-1", "org", "user")).thenThrow(invisible);

        assertError(() -> service.pageProjects(request, "user", "org"),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
        verifyNoInteractions(extProjectMapper);
    }

    @Test
    void pageProjectsReturnsMemberScopedRowsAndBatchFillsOwnerNames() {
        DeliveryProjectPageRequest request = new DeliveryProjectPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setCustomerId("cust-1");
        request.setKeyword("  海报  ");
        when(accessService.requireReadableCustomer("cust-1", "org", "user")).thenReturn(customer());
        DeliveryProjectListResponse first = new DeliveryProjectListResponse();
        first.setId("proj-1");
        first.setName("招新海报");
        first.setOwnerId("owner-1");
        first.setStatus(DeliveryProjectStatus.ACTIVE.name());
        DeliveryProjectListResponse second = new DeliveryProjectListResponse();
        second.setId("proj-2");
        second.setName("海报二期");
        second.setOwnerId("owner-2");
        second.setStatus(DeliveryProjectStatus.ARCHIVED.name());
        when(extProjectMapper.pageProjects("cust-1", "海报", "org", "user")).thenReturn(List.of(first, second));
        when(userQueryService.getUserNameMap(List.of("owner-1", "owner-2")))
                .thenReturn(Map.of("owner-1", "甲", "owner-2", "戊"));

        Pager<List<DeliveryProjectListResponse>> pager = service.pageProjects(request, "user", "org");

        assertEquals(2, pager.getList().size());
        assertEquals("甲", pager.getList().get(0).getOwnerName());
        assertEquals("戊", pager.getList().get(1).getOwnerName());
        assertEquals(1, pager.getCurrent());
        assertEquals(10, pager.getPageSize());
    }

    @Test
    void saveMembersRejectsDuplicateUsersBeforeLockingProject() {
        DeliveryMemberSaveRequest request = membersRequest(0, member("u-1", "DELIVERER"), member("u-1", "REVIEWER"));

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.member_duplicate");
        verifyNoInteractions(extProjectMapper, extMemberMapper, projectMapper, eventService);
    }

    @Test
    void saveMembersRejectsOwnerRoleBecauseOnlyDelivererAndReviewerAreAccepted() {
        DeliveryMemberSaveRequest request = membersRequest(0, member("u-1", "OWNER"));

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.member_role_invalid");
        verifyNoInteractions(extProjectMapper);
    }

    @Test
    void saveMembersRejectsMissingExpectedVersion() {
        DeliveryMemberSaveRequest request = new DeliveryMemberSaveRequest();
        request.setProjectId("proj-1");
        request.setMembers(List.of(member("u-1", "DELIVERER")));

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.expected_version_required");
        verifyNoInteractions(extProjectMapper);
    }

    @Test
    void saveMembersRejectsStaleExpectedVersionWithConflict() {
        DeliveryProject project = project(2);
        DeliveryMemberSaveRequest request = membersRequest(1, member("u-1", "DELIVERER"));
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.version_stale");
        verifyNoInteractions(extMemberMapper, memberMapper, projectMapper, eventService);
    }

    @Test
    void saveMembersRejectsArchivedProjectWithConflict() {
        DeliveryProject project = project(0);
        DeliveryMemberSaveRequest request = membersRequest(0, member("u-1", "DELIVERER"));
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        GenericException closed = DeliveryErrors.conflict("delivery.conflict.project_closed");
        doThrow(closed).when(accessService).requireProjectActive(project);

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.project_closed");
        verifyNoInteractions(extMemberMapper, memberMapper, projectMapper, eventService);
    }

    @Test
    void saveMembersRejectsOwnerInMemberList() {
        DeliveryProject project = project(0);
        DeliveryMemberSaveRequest request = membersRequest(0, member("owner", "DELIVERER"));
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.member_is_owner");
        verifyNoInteractions(extMemberMapper, memberMapper, projectMapper, eventService);
    }

    @Test
    void saveMembersRejectsUserOutsideOrganizationAndUnreadableCustomer() {
        DeliveryProject project = project(0);
        DeliveryMemberSaveRequest request = membersRequest(0, member("outsider", "DELIVERER"));
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        when(accessService.isOrganizationUser("outsider", "org")).thenReturn(false);

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.member_not_in_org");

        when(accessService.isOrganizationUser("u-1", "org")).thenReturn(true);
        when(accessService.isCustomerReadableForUser(customer(), "u-1", "org")).thenReturn(false);
        DeliveryMemberSaveRequest readableRequest = membersRequest(0, member("u-1", "DELIVERER"));

        assertError(() -> service.saveMembers(readableRequest, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.member_customer_unreadable");
        verifyNoInteractions(extMemberMapper, memberMapper, projectMapper, eventService);
    }

    @Test
    void saveMembersKeepsReviewerWhileMilestonesAreInReview() {
        DeliveryProject project = project(0);
        DeliveryMemberSaveRequest request = membersRequest(0, member("u-1", "DELIVERER"));
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        when(accessService.isOrganizationUser("u-1", "org")).thenReturn(true);
        when(accessService.isCustomerReadableForUser(customer(), "u-1", "org")).thenReturn(true);
        when(milestoneMapper.countByExample(any(DeliveryMilestone.class))).thenReturn(1L);

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.reviewer_required");
        verifyNoInteractions(extMemberMapper, memberMapper, projectMapper, eventService);
    }

    @Test
    void saveMembersReplacesRosterAndIncrementsProjectLockVersion() {
        DeliveryProject project = project(2);
        DeliveryMemberSaveRequest request = membersRequest(2, member("u-deliverer", "DELIVERER"),
                member("u-reviewer", "REVIEWER"));
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        when(accessService.isOrganizationUser("u-deliverer", "org")).thenReturn(true);
        when(accessService.isOrganizationUser("u-reviewer", "org")).thenReturn(true);
        when(accessService.isCustomerReadableForUser(customer(), "u-deliverer", "org")).thenReturn(true);
        when(accessService.isCustomerReadableForUser(customer(), "u-reviewer", "org")).thenReturn(true);
        when(milestoneMapper.countByExample(any(DeliveryMilestone.class))).thenReturn(1L);
        when(IDGenerator.nextStr()).thenReturn("member-1", "member-2");
        when(extProjectMapper.increaseLockVersion(eq("proj-1"),
                eq("org"), eq(2),
                eq("owner"), anyLong())).thenReturn(1);
        when(userQueryService.getUserNameMap(List.of("u-deliverer", "u-reviewer")))
                .thenReturn(Map.of("u-deliverer", "乙", "u-reviewer", "丙"));
        DeliveryMember oldDelivererAsReviewer = existingMember("u-deliverer", "REVIEWER");
        DeliveryMember oldRemoved = existingMember("u-removed", "DELIVERER");
        when(memberMapper.select(any(DeliveryMember.class))).thenReturn(List.of(oldDelivererAsReviewer, oldRemoved));

        DeliveryMemberSaveResponse response = service.saveMembers(request, "owner", "org");

        assertEquals("proj-1", response.getProjectId());
        assertEquals(3, response.getLockVersion());
        assertEquals(2, response.getMembers().size());
        assertEquals("乙", response.getMembers().get(0).getUserName());
        assertEquals("DELIVERER", response.getMembers().get(0).getRole());
        assertEquals("丙", response.getMembers().get(1).getUserName());
        assertEquals("REVIEWER", response.getMembers().get(1).getRole());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DeliveryMember>> captor = ArgumentCaptor.forClass(List.class);
        verify(memberMapper).batchInsert(captor.capture());
        List<DeliveryMember> rows = captor.getValue();
        assertEquals(2, rows.size());
        assertEquals("member-1", rows.get(0).getId());
        assertEquals("proj-1", rows.get(0).getProjectId());
        assertEquals("u-deliverer", rows.get(0).getUserId());
        assertEquals("DELIVERER", rows.get(0).getRole());
        assertEquals("org", rows.get(0).getOrganizationId());
        assertEquals("owner", rows.get(0).getCreateUser());
        assertEquals("owner", rows.get(0).getUpdateUser());
        assertNotNull(rows.get(0).getCreateTime());
        assertEquals(rows.get(0).getCreateTime(), rows.get(0).getUpdateTime());
        assertEquals("member-2", rows.get(1).getId());
        assertEquals("REVIEWER", rows.get(1).getRole());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DeliveryEventService.MemberChange>> changeCaptor = ArgumentCaptor.forClass(List.class);
        verify(eventService).recordMemberChanges(eq("org"), eq("proj-1"), eq("owner"),
                changeCaptor.capture(), eq(rows.get(0).getCreateTime()));
        assertEquals(List.of(
                DeliveryEventService.MemberChange.roleChanged("u-deliverer", "REVIEWER", "DELIVERER"),
                DeliveryEventService.MemberChange.removed("u-removed", "DELIVERER"),
                DeliveryEventService.MemberChange.added("u-reviewer", "REVIEWER")), changeCaptor.getValue());

        InOrder order = inOrder(extProjectMapper, extMemberMapper, memberMapper, eventService);
        order.verify(extProjectMapper).selectForUpdate("proj-1", "org");
        order.verify(extProjectMapper).increaseLockVersion("proj-1", "org", 2, "owner", rows.get(0).getCreateTime());
        order.verify(memberMapper).select(any(DeliveryMember.class));
        order.verify(extMemberMapper).deleteByProject("org", "proj-1");
        order.verify(memberMapper).batchInsert(rows);
        order.verify(eventService).recordMemberChanges(eq("org"), eq("proj-1"), eq("owner"), any(), anyLong());
        verify(projectMapper, never()).insert(any(DeliveryProject.class));
    }

    @Test
    void saveMembersAllowsClearingRosterWhenNothingIsInReview() {
        DeliveryProject project = project(0);
        DeliveryMemberSaveRequest request = membersRequest(0);
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        when(milestoneMapper.countByExample(any(DeliveryMilestone.class))).thenReturn(0L);
        when(extProjectMapper.increaseLockVersion(eq("proj-1"),
                eq("org"), eq(0),
                eq("owner"), anyLong())).thenReturn(1);

        DeliveryMemberSaveResponse response = service.saveMembers(request, "owner", "org");

        assertEquals(1, response.getLockVersion());
        assertEquals(0, response.getMembers().size());
        verify(extMemberMapper).deleteByProject("org", "proj-1");
        verify(memberMapper, never()).batchInsert(anyList());
        verify(eventService).recordMemberChanges(eq("org"), eq("proj-1"), eq("owner"), eq(List.of()), anyLong());
    }

    @Test
    void saveMembersRollsBackSemanticsWhenConditionalUpdateLosesRace() {
        DeliveryProject project = project(0);
        DeliveryMemberSaveRequest request = membersRequest(0, member("u-1", "DELIVERER"));
        when(extProjectMapper.selectForUpdate("proj-1", "org")).thenReturn(project);
        when(accessService.requireOwnerWriteAccess(project, "owner", "org")).thenReturn(customer());
        when(accessService.isOrganizationUser("u-1", "org")).thenReturn(true);
        when(accessService.isCustomerReadableForUser(customer(), "u-1", "org")).thenReturn(true);
        when(milestoneMapper.countByExample(any(DeliveryMilestone.class))).thenReturn(0L);
        when(extProjectMapper.increaseLockVersion(eq("proj-1"),
                eq("org"), eq(0),
                eq("owner"), anyLong())).thenReturn(0);

        assertError(() -> service.saveMembers(request, "owner", "org"),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.version_stale");
        verify(extMemberMapper, never()).deleteByProject(anyString(), anyString());
        verify(memberMapper, never()).batchInsert(anyList());
        verifyNoInteractions(eventService);
    }

    private DeliveryMember existingMember(String userId, String role) {
        DeliveryMember member = new DeliveryMember();
        member.setId("member-" + userId);
        member.setProjectId("proj-1");
        member.setUserId(userId);
        member.setRole(role);
        member.setOrganizationId("org");
        return member;
    }

    private void assertError(org.junit.jupiter.api.function.Executable executable, CrmHttpResultCode code,
            String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(code, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }

    private DeliveryMemberItemRequest member(String userId, String role) {
        DeliveryMemberItemRequest item = new DeliveryMemberItemRequest();
        item.setUserId(userId);
        item.setRole(role);
        return item;
    }

    private DeliveryMemberSaveRequest membersRequest(int expectedVersion, DeliveryMemberItemRequest... members) {
        DeliveryMemberSaveRequest request = new DeliveryMemberSaveRequest();
        request.setProjectId("proj-1");
        request.setExpectedVersion(expectedVersion);
        request.setMembers(List.of(members));
        return request;
    }

    private Customer customer() {
        Customer customer = new Customer();
        customer.setId("cust-1");
        customer.setOrganizationId("org");
        customer.setOwner("owner");
        customer.setInSharedPool(false);
        return customer;
    }

    private DeliveryProject project(int lockVersion) {
        DeliveryProject project = new DeliveryProject();
        project.setId("proj-1");
        project.setCustomerId("cust-1");
        project.setOwnerId("owner");
        project.setStatus(DeliveryProjectStatus.ACTIVE.name());
        project.setLockVersion(lockVersion);
        project.setOrganizationId("org");
        return project;
    }
}

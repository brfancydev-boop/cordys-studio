package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.domain.DeliveryRevision;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 交付版本附件独立权限分支单测：识别版本资源、同组织链路校验、项目成员/负责人/客户可读条件、写路径恒拒绝。
 */
@SuppressWarnings("unchecked")
class DeliveryAttachmentPermissionServiceTest {

    private static final String ORG = "org";
    private static final String USER = "user";
    private static final String REVISION = "rev-1";
    private static final String MILESTONE = "ms-1";
    private static final String PROJECT = "proj-1";
    private static final String CUSTOMER = "cust-1";

    private final DeliveryAttachmentPermissionService service = new DeliveryAttachmentPermissionService();
    private final BaseMapper<DeliveryRevision> revisionMapper = mock(BaseMapper.class);
    private final BaseMapper<DeliveryMilestone> milestoneMapper = mock(BaseMapper.class);
    private final BaseMapper<DeliveryProject> projectMapper = mock(BaseMapper.class);
    private final DeliveryAccessService accessService = mock(DeliveryAccessService.class);
    private MockedStatic<Translator> translator;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "revisionMapper", revisionMapper);
        ReflectionTestUtils.setField(service, "milestoneMapper", milestoneMapper);
        ReflectionTestUtils.setField(service, "projectMapper", projectMapper);
        ReflectionTestUtils.setField(service, "accessService", accessService);
        translator = mockStatic(Translator.class);
        translator.when(() -> Translator.get(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        translator.close();
    }

    @Test
    void isRevisionResourceOnlyTrueForExistingRevisionRows() {
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(new DeliveryRevision());
        when(revisionMapper.selectByPrimaryKey("unknown")).thenReturn(null);

        assertTrue(service.isRevisionResource(REVISION));
        assertFalse(service.isRevisionResource("unknown"));
        assertFalse(service.isRevisionResource(null));
        assertFalse(service.isRevisionResource("  "));

        verify(revisionMapper).selectByPrimaryKey(REVISION);
        verify(revisionMapper).selectByPrimaryKey("unknown");
        verifyNoInteractions(milestoneMapper, projectMapper, accessService);
    }

    @Test
    void rejectsBlankRevisionOrganizationOrUserAsInvisible() {
        assertInvisible(() -> service.checkRevisionReadPermission(null, ORG, USER));
        assertInvisible(() -> service.checkRevisionReadPermission(" ", ORG, USER));
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, " ", USER));
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, null));

        verifyNoInteractions(revisionMapper, milestoneMapper, projectMapper, accessService);
    }

    @Test
    void rejectsMissingOrCrossOrganizationRevision() {
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(null);
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        DeliveryRevision foreign = revision("other-org");
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(foreign);
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        verifyNoInteractions(milestoneMapper, projectMapper, accessService);
    }

    @Test
    void rejectsMissingOrCrossOrganizationMilestone() {
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(revision(ORG));
        when(milestoneMapper.selectByPrimaryKey(MILESTONE)).thenReturn(null);
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        DeliveryMilestone foreign = milestone("other-org");
        when(milestoneMapper.selectByPrimaryKey(MILESTONE)).thenReturn(foreign);
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        verifyNoInteractions(projectMapper, accessService);
    }

    @Test
    void rejectsMissingOrCrossOrganizationProject() {
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(revision(ORG));
        when(milestoneMapper.selectByPrimaryKey(MILESTONE)).thenReturn(milestone(ORG));
        when(projectMapper.selectByPrimaryKey(PROJECT)).thenReturn(null);
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        DeliveryProject foreign = project("other-org", "owner");
        when(projectMapper.selectByPrimaryKey(PROJECT)).thenReturn(foreign);
        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        verifyNoInteractions(accessService);
    }

    @Test
    void rejectsUserWhoIsNeitherOwnerNorCurrentProjectMember() {
        DeliveryRevision revision = revision(ORG);
        DeliveryMilestone milestone = milestone(ORG);
        DeliveryProject project = project(ORG, "owner");
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(revision);
        when(milestoneMapper.selectByPrimaryKey(MILESTONE)).thenReturn(milestone);
        when(projectMapper.selectByPrimaryKey(PROJECT)).thenReturn(project);
        when(accessService.isProjectMember(ORG, PROJECT, USER)).thenReturn(false);

        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        verify(accessService, never()).requireReadableCustomer(anyString(), anyString(), anyString());
    }

    @Test
    void allowsProjectOwnerWithoutMembershipLookup() {
        DeliveryRevision revision = revision(ORG);
        DeliveryMilestone milestone = milestone(ORG);
        DeliveryProject project = project(ORG, USER);
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(revision);
        when(milestoneMapper.selectByPrimaryKey(MILESTONE)).thenReturn(milestone);
        when(projectMapper.selectByPrimaryKey(PROJECT)).thenReturn(project);

        assertDoesNotThrow(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        verify(accessService, never()).isProjectMember(anyString(), anyString(), anyString());
        verify(accessService).requireReadableCustomer(CUSTOMER, ORG, USER);
    }

    @Test
    void allowsProjectMemberWhenCustomerIsReadable() {
        DeliveryRevision revision = revision(ORG);
        DeliveryMilestone milestone = milestone(ORG);
        DeliveryProject project = project(ORG, "owner");
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(revision);
        when(milestoneMapper.selectByPrimaryKey(MILESTONE)).thenReturn(milestone);
        when(projectMapper.selectByPrimaryKey(PROJECT)).thenReturn(project);
        when(accessService.isProjectMember(ORG, PROJECT, USER)).thenReturn(true);

        assertDoesNotThrow(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));

        verify(accessService).requireReadableCustomer(CUSTOMER, ORG, USER);
    }

    @Test
    void propagatesCustomerReadFailureForProjectMembers() {
        DeliveryRevision revision = revision(ORG);
        DeliveryMilestone milestone = milestone(ORG);
        DeliveryProject project = project(ORG, "owner");
        when(revisionMapper.selectByPrimaryKey(REVISION)).thenReturn(revision);
        when(milestoneMapper.selectByPrimaryKey(MILESTONE)).thenReturn(milestone);
        when(projectMapper.selectByPrimaryKey(PROJECT)).thenReturn(project);
        when(accessService.isProjectMember(ORG, PROJECT, USER)).thenReturn(true);
        doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible"))
                .when(accessService).requireReadableCustomer(CUSTOMER, ORG, USER);

        assertInvisible(() -> service.checkRevisionReadPermission(REVISION, ORG, USER));
    }

    @Test
    void rejectsEveryRevisionWriteWithImmutableMessage() {
        assertError(service::rejectRevisionWrite, "delivery.file.immutable");

        verifyNoInteractions(revisionMapper, milestoneMapper, projectMapper, accessService);
    }

    private DeliveryRevision revision(String organizationId) {
        DeliveryRevision revision = new DeliveryRevision();
        revision.setId(REVISION);
        revision.setMilestoneId(MILESTONE);
        revision.setOrganizationId(organizationId);
        return revision;
    }

    private DeliveryMilestone milestone(String organizationId) {
        DeliveryMilestone milestone = new DeliveryMilestone();
        milestone.setId(MILESTONE);
        milestone.setProjectId(PROJECT);
        milestone.setOrganizationId(organizationId);
        return milestone;
    }

    private DeliveryProject project(String organizationId, String ownerId) {
        DeliveryProject project = new DeliveryProject();
        project.setId(PROJECT);
        project.setCustomerId(CUSTOMER);
        project.setOwnerId(ownerId);
        project.setOrganizationId(organizationId);
        return project;
    }

    private void assertInvisible(Executable executable) {
        assertError(executable, "delivery.resource.invisible");
    }

    private void assertError(Executable executable, String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(CrmHttpResultCode.FORBIDDEN, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }
}

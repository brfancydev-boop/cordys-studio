package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryMember;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.domain.DeliveryReceipt;
import cn.cordys.crm.delivery.domain.DeliveryRevision;
import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;
import cn.cordys.crm.delivery.dto.request.DeliveryRevisionSubmitRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryRevisionSubmitResponse;
import cn.cordys.crm.delivery.mapper.ExtDeliveryMilestoneMapper;
import cn.cordys.crm.delivery.mapper.ExtDeliveryProjectMapper;
import cn.cordys.crm.delivery.mapper.ExtDeliveryReceiptMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

/**
 * 提交版本命令的服务层单测：参数与请求号校验、锁序与权限、回执重放/异载荷冲突、
 * 状态与 expectedVersion 冲突、首次冻结与重交沿用、可用验收人、条件更新失败与回执唯一键冲突重试。
 */
class DeliveryRevisionServiceTest {

    private static final String ORG = "org";
    private static final String USER = "deliverer";
    private static final String MILESTONE = "ms-1";
    private static final String PROJECT = "proj-1";
    private static final String REQUEST_ID = "req-12345678";

    private final DeliveryRevisionService service = new DeliveryRevisionService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryRevision> revisionMapper = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryReceipt> receiptMapper = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<DeliveryMember> memberMapper = mock(BaseMapper.class);
    private final ExtDeliveryProjectMapper extProjectMapper = mock(ExtDeliveryProjectMapper.class);
    private final ExtDeliveryMilestoneMapper extMilestoneMapper = mock(ExtDeliveryMilestoneMapper.class);
    private final ExtDeliveryReceiptMapper extReceiptMapper = mock(ExtDeliveryReceiptMapper.class);
    private final DeliveryAccessService accessService = mock(DeliveryAccessService.class);
    private final DeliveryEventService eventService = mock(DeliveryEventService.class);
    private final DeliveryRevisionFileBinder binder = mock(DeliveryRevisionFileBinder.class);
    private final DeliveryRevisionFileValidator fileValidator = mock(DeliveryRevisionFileValidator.class);
    private final RecordingTransactionManager transactionManager = new RecordingTransactionManager();
    private MockedStatic<Translator> translator;
    private MockedStatic<IDGenerator> idGenerator;

    private DeliveryProject project;
    private DeliveryMilestone milestone;
    private Customer customer;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "revisionMapper", revisionMapper);
        ReflectionTestUtils.setField(service, "receiptMapper", receiptMapper);
        ReflectionTestUtils.setField(service, "memberMapper", memberMapper);
        ReflectionTestUtils.setField(service, "extProjectMapper", extProjectMapper);
        ReflectionTestUtils.setField(service, "extMilestoneMapper", extMilestoneMapper);
        ReflectionTestUtils.setField(service, "extReceiptMapper", extReceiptMapper);
        ReflectionTestUtils.setField(service, "accessService", accessService);
        ReflectionTestUtils.setField(service, "eventService", eventService);
        ReflectionTestUtils.setField(service, "transactionManager", transactionManager);
        ReflectionTestUtils.setField(service, "fileBinder", binder);
        ReflectionTestUtils.setField(service, "fileValidator", fileValidator);
        IdGeneratorTestInitializer.ensureInitialized();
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
    void firstSubmitWritesRevisionFilesEventAndReceiptInLockOrder() {
        stubHappyPath("  日期与报名页一致  ");

        DeliveryRevisionSubmitResponse response = service.submitRevision(request(), USER, ORG);

        ArgumentCaptor<DeliveryRevision> revisionCaptor = ArgumentCaptor.forClass(DeliveryRevision.class);
        ArgumentCaptor<DeliveryReceipt> receiptCaptor = ArgumentCaptor.forClass(DeliveryReceipt.class);
        ArgumentCaptor<DeliveryRevisionFileBinder.BindCommand> bindCaptor =
                ArgumentCaptor.forClass(DeliveryRevisionFileBinder.BindCommand.class);
        InOrder order = inOrder(extProjectMapper, accessService, extReceiptMapper, extMilestoneMapper,
                revisionMapper, binder, eventService, receiptMapper);
        order.verify(extProjectMapper).selectForUpdate(PROJECT, ORG);
        order.verify(accessService).requireDelivererAccess(project, USER, ORG);
        order.verify(extReceiptMapper).selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID);
        order.verify(extMilestoneMapper).selectForUpdate(MILESTONE, ORG, PROJECT);
        order.verify(extMilestoneMapper).submitRevision(eq(MILESTONE), eq(ORG), eq(PROJECT), eq("rev-1"),
                eq(1), eq(0), eq(0), eq(USER), anyLong());
        order.verify(revisionMapper).insert(revisionCaptor.capture());
        order.verify(binder).bind(bindCaptor.capture());
        order.verify(eventService).recordRevisionSubmitted(eq(ORG), eq(PROJECT), eq(MILESTONE), eq("rev-1"),
                eq(USER), eq("OPEN"), eq("IN_REVIEW"), eq(REQUEST_ID), anyLong());
        order.verify(receiptMapper).insert(receiptCaptor.capture());

        DeliveryRevision revision = revisionCaptor.getValue();
        assertEquals("rev-1", revision.getId());
        assertEquals(MILESTONE, revision.getMilestoneId());
        assertEquals(1, revision.getRevisionNo());
        assertEquals("首次提交说明", revision.getSummary());
        assertEquals("日期与报名页一致", revision.getCriteriaSnapshot());
        assertEquals(USER, revision.getSubmittedBy());
        assertEquals(USER, revision.getCreateUser());
        assertEquals(USER, revision.getUpdateUser());
        assertEquals(ORG, revision.getOrganizationId());
        assertEquals(revision.getSubmittedAt(), revision.getCreateTime());
        assertEquals(revision.getCreateTime(), revision.getUpdateTime());

        DeliveryRevisionFileBinder.BindCommand bind = bindCaptor.getValue();
        assertEquals(ORG, bind.organizationId());
        assertEquals(PROJECT, bind.projectId());
        assertEquals(MILESTONE, bind.milestoneId());
        assertEquals("rev-1", bind.revisionId());
        assertEquals(REQUEST_ID, bind.requestId());
        assertEquals(USER, bind.operatorId());
        assertEquals(List.of("tmp-1", "tmp-2"), bind.tempFileIds());
        assertEquals(revision.getSubmittedAt(), bind.submitTime());
        assertEquals(2, bind.files().size());
        assertEquals(validated("tmp-1"), bind.files().get(0));
        assertEquals(validated("tmp-2"), bind.files().get(1));
        verify(fileValidator).requireUnused(List.of("tmp-1", "tmp-2"));

        DeliveryReceipt receipt = receiptCaptor.getValue();
        assertEquals("receipt-1", receipt.getId());
        assertEquals(USER, receipt.getActorId());
        assertEquals("SUBMIT_REVISION", receipt.getCommand());
        assertEquals(REQUEST_ID, receipt.getRequestId());
        assertEquals(DeliveryPayloadHasher.submitHash(PROJECT, MILESTONE, 0, "首次提交说明",
                List.of("tmp-1", "tmp-2")), receipt.getPayloadHash());
        assertEquals("rev-1", receipt.getResultRef());
        assertEquals(ORG, receipt.getOrganizationId());
        assertEquals(USER, receipt.getCreateUser());
        assertEquals(receipt.getCreateTime(), revision.getSubmittedAt());

        assertEquals("rev-1", response.getRevisionId());
        assertEquals(MILESTONE, response.getMilestoneId());
        assertEquals(1, response.getRevisionNo());
        assertEquals("IN_REVIEW", response.getStatus());
        assertEquals(1, response.getLockVersion());
        assertEquals(revision.getSubmittedAt(), response.getSubmittedAt());
        assertFalse(response.getReplayed());
        assertEquals(2, response.getFiles().size());
        assertEquals("att-1", response.getFiles().get(0).getAttachmentId());
        assertEquals("招新海报.pdf", response.getFiles().get(0).getFileName());
        assertEquals(1024L, response.getFiles().get(0).getSize());
        assertEquals("a".repeat(64), response.getFiles().get(0).getSha256());
        assertEquals("att-2", response.getFiles().get(1).getAttachmentId());
        assertEquals("预览图.png", response.getFiles().get(1).getFileName());

        assertEquals(1, transactionManager.beginCount());
        assertEquals(TransactionDefinition.ISOLATION_READ_COMMITTED, transactionManager.lastIsolation());
    }

    @Test
    void validationRejectsBadRequestsBeforeOpeningTransaction() {
        assertError(() -> service.submitRevision(null, USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.invalid");
        assertError(() -> service.submitRevision(requestWith("   ", 0, "说明", List.of("tmp-1"), REQUEST_ID),
                USER, ORG), CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.milestone_required");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, null, "说明", List.of("tmp-1"),
                REQUEST_ID), USER, ORG), CrmHttpResultCode.VALIDATE_FAILED,
                "delivery.param.expected_version_required");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "   ", List.of("tmp-1"), REQUEST_ID),
                USER, ORG), CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.summary_required");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "x".repeat(1001),
                List.of("tmp-1"), REQUEST_ID), USER, ORG), CrmHttpResultCode.VALIDATE_FAILED,
                "delivery.param.summary_too_long");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明", List.of(), REQUEST_ID),
                USER, ORG), CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_required");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明", null, REQUEST_ID),
                USER, ORG), CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_required");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明",
                List.of("f1", "f2", "f3", "f4", "f5", "f6"), REQUEST_ID), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_too_many");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明",
                List.of("tmp-1", " tmp-1 "), REQUEST_ID), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_duplicate");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明",
                List.of("bad id!"), REQUEST_ID), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.file_id_invalid");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明", List.of("   "), REQUEST_ID),
                USER, ORG), CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.file_id_invalid");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明",
                List.of("x".repeat(33)), REQUEST_ID), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.file_id_invalid");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明", List.of("tmp-1"), null),
                USER, ORG), CrmHttpResultCode.VALIDATE_FAILED, "delivery.request_id.invalid");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明", List.of("tmp-1"), "short"),
                USER, ORG), CrmHttpResultCode.VALIDATE_FAILED, "delivery.request_id.invalid");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明", List.of("tmp-1"),
                "bad id with space"), USER, ORG), CrmHttpResultCode.VALIDATE_FAILED,
                "delivery.request_id.invalid");
        assertError(() -> service.submitRevision(requestWith(MILESTONE, 0, "说明", List.of("tmp-1"),
                "r".repeat(65)), USER, ORG), CrmHttpResultCode.VALIDATE_FAILED,
                "delivery.request_id.invalid");

        assertEquals(0, transactionManager.beginCount());
        verifyNoInteractions(extProjectMapper, extMilestoneMapper, extReceiptMapper, revisionMapper, receiptMapper,
                memberMapper, accessService, eventService, binder);
    }

    @Test
    void submitFailsClosedWhenNoFileBinderIsRegistered() {
        ReflectionTestUtils.setField(service, "fileBinder", null);
        stubHappyPath("日期一致");
        ReflectionTestUtils.setField(service, "fileBinder", null);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.unavailable");

        assertEquals(0, transactionManager.beginCount());
        verifyNoInteractions(extProjectMapper, extMilestoneMapper, extReceiptMapper, revisionMapper, receiptMapper,
                memberMapper, accessService, eventService, binder);
    }

    @Test
    void sameRequestSamePayloadReplaysStoredRevisionWithoutWrites() {
        stubHappyPath("日期一致");
        String payloadHash = DeliveryPayloadHasher.submitHash(PROJECT, MILESTONE, 0, "首次提交说明",
                List.of("tmp-1", "tmp-2"));
        DeliveryReceipt existing = receipt("rev-old", payloadHash);
        when(extReceiptMapper.selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID)).thenReturn(existing);
        DeliveryRevision stored = revision("rev-old", MILESTONE, 2, 9000L);
        when(revisionMapper.selectByPrimaryKey("rev-old")).thenReturn(stored);

        DeliveryRevisionSubmitResponse response = service.submitRevision(request(), USER, ORG);

        assertEquals("rev-old", response.getRevisionId());
        assertEquals(MILESTONE, response.getMilestoneId());
        assertEquals(2, response.getRevisionNo());
        assertEquals(9000L, response.getSubmittedAt());
        assertEquals(Boolean.TRUE, response.getReplayed());
        assertNull(response.getStatus());
        assertNull(response.getLockVersion());
        assertNull(response.getFiles());

        verify(extMilestoneMapper, never()).selectForUpdate(anyString(), anyString(), anyString());
        verify(extMilestoneMapper, never()).submitRevision(anyString(), anyString(), anyString(), anyString(),
                eq(0), eq(0), eq(0), anyString(), anyLong());
        verify(revisionMapper).selectByPrimaryKey("rev-old");
        verify(revisionMapper, never()).insert(any(DeliveryRevision.class));
        verifyNoInteractions(binder, eventService, receiptMapper);
        assertEquals(1, transactionManager.beginCount());
    }

    @Test
    void sameRequestWithDifferentPayloadReturnsRequestConflict() {
        stubHappyPath("日期一致");
        String oldHash = DeliveryPayloadHasher.submitHash(PROJECT, MILESTONE, 0, "旧说明",
                List.of("tmp-1", "tmp-2"));
        when(extReceiptMapper.selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID))
                .thenReturn(receipt("rev-old", oldHash));

        GenericException exception = assertThrows(GenericException.class,
                () -> service.submitRevision(request(), USER, ORG));

        assertSame(CrmHttpResultCode.REQUEST_CONFLICT, exception.getErrorCode());
        assertEquals(101409, exception.getErrorCode().getCode());
        assertEquals("delivery.request.reused", exception.getMessage());
        verifyNoInteractions(revisionMapper, binder, eventService, receiptMapper);
        verify(extMilestoneMapper, never()).selectForUpdate(anyString(), anyString(), anyString());
    }

    @Test
    void permissionIsCheckedBeforeReceiptLookup() {
        stubHappyPath("日期一致");
        GenericException invisible = new GenericException(CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
        when(accessService.requireDelivererAccess(project, USER, ORG)).thenThrow(invisible);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");

        verifyNoInteractions(extReceiptMapper, revisionMapper, receiptMapper, memberMapper, binder, eventService);
        verify(extMilestoneMapper, never()).selectForUpdate(anyString(), anyString(), anyString());
        assertEquals(1, transactionManager.beginCount());
    }

    @Test
    void actionForbiddenFromAccessCheckIsPropagatedWithoutWrites() {
        stubHappyPath("日期一致");
        GenericException forbidden = new GenericException(CrmHttpResultCode.FORBIDDEN, "delivery.action.forbidden");
        when(accessService.requireDelivererAccess(project, USER, ORG)).thenThrow(forbidden);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.FORBIDDEN, "delivery.action.forbidden");

        verifyNoInteractions(extReceiptMapper, revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void unknownMilestoneReturnsInvisibleWithoutLockingProject() {
        when(extMilestoneMapper.selectProjectId(MILESTONE, ORG)).thenReturn(null);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");

        verifyNoInteractions(extProjectMapper, accessService, extReceiptMapper, revisionMapper, receiptMapper,
                binder, eventService);
    }

    @Test
    void missingProjectRowReturnsInvisibleBeforeReceiptLookup() {
        when(extMilestoneMapper.selectProjectId(MILESTONE, ORG)).thenReturn(PROJECT);
        when(extProjectMapper.selectForUpdate(PROJECT, ORG)).thenReturn(null);
        GenericException invisible = new GenericException(CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");
        when(accessService.requireDelivererAccess(null, USER, ORG)).thenThrow(invisible);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");

        verifyNoInteractions(extReceiptMapper, revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void missingMilestoneAfterLockReturnsNotFound() {
        stubHappyPath("日期一致");
        when(extMilestoneMapper.selectForUpdate(MILESTONE, ORG, PROJECT)).thenReturn(null);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.NOT_FOUND, "delivery.not_found");

        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
        verify(extMilestoneMapper, never()).submitRevision(anyString(), anyString(), anyString(), anyString(),
                eq(0), eq(0), eq(0), anyString(), anyLong());
    }

    @Test
    void archivedProjectIsRejectedWithProjectClosedConflict() {
        stubHappyPath("日期一致");
        project.setStatus(DeliveryProjectStatus.ARCHIVED.name());

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.project_closed");

        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
        verify(extMilestoneMapper, never()).submitRevision(anyString(), anyString(), anyString(), anyString(),
                eq(0), eq(0), eq(0), anyString(), anyLong());
    }

    @Test
    void milestoneAlreadyInReviewOrAcceptedIsRejectedWithStateConflict() {
        stubHappyPath("日期一致");
        milestone.setStatus("IN_REVIEW");
        milestone.setRevisionNo(1);
        milestone.setLockVersion(1);
        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.revision_changed");

        milestone.setStatus("ACCEPTED");
        milestone.setLockVersion(2);
        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.milestone_closed");

        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void staleExpectedVersionIsRejectedWithVersionStaleConflict() {
        stubHappyPath("日期一致");
        DeliveryRevisionSubmitRequest stale = request();
        stale.setExpectedVersion(1);

        assertError(() -> service.submitRevision(stale, USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.version_stale");

        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
        verify(extMilestoneMapper, never()).submitRevision(anyString(), anyString(), anyString(), anyString(),
                eq(0), eq(0), eq(0), anyString(), anyLong());
    }

    @Test
    void failedConditionalUpdateRollsBackWithoutFurtherWrites() {
        stubHappyPath("日期一致");
        when(extMilestoneMapper.submitRevision(eq(MILESTONE), eq(ORG), eq(PROJECT), eq("rev-1"), eq(1), eq(0),
                eq(0), eq(USER), anyLong())).thenReturn(0);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.revision_changed");

        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void firstSubmitWithBlankCriteriaIsRejectedBeforeAnyWrite() {
        stubHappyPath("   ");

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.criteria_required");

        verify(extMilestoneMapper, never()).submitRevision(anyString(), anyString(), anyString(), anyString(),
                eq(0), eq(0), eq(0), anyString(), anyLong());
        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void resubmitUsesNextRevisionNumberAndFrozenCriteriaFromPreviousRevision() {
        stubHappyPath("被改动的标准");
        milestone.setStatus("CHANGES_REQUESTED");
        milestone.setRevisionNo(1);
        milestone.setLockVersion(2);
        milestone.setCurrentRevisionId("rev-v1");
        DeliveryRevision v1 = revision("rev-v1", MILESTONE, 1, 1000L);
        v1.setCriteriaSnapshot("首次冻结标准");
        when(revisionMapper.selectOne(any(DeliveryRevision.class))).thenReturn(v1);
        when(extMilestoneMapper.submitRevision(eq(MILESTONE), eq(ORG), eq(PROJECT), eq("rev-2"), eq(2), eq(2),
                eq(1), eq(USER), anyLong())).thenReturn(1);
        idGenerator.when(IDGenerator::nextStr).thenReturn("rev-2", "receipt-2");
        List<DeliveryRevisionFile> files = List.of(fileRow("att-1", "招新海报.pdf", 1024L, "a".repeat(64)));
        when(binder.bind(any())).thenReturn(files);
        DeliveryRevisionSubmitRequest resubmit = requestWith(MILESTONE, 2, "  修订后再次提交  ",
                List.of("tmp-3"), "req-87654321");

        DeliveryRevisionSubmitResponse response = service.submitRevision(resubmit, USER, ORG);

        ArgumentCaptor<DeliveryRevision> revisionCaptor = ArgumentCaptor.forClass(DeliveryRevision.class);
        ArgumentCaptor<DeliveryReceipt> receiptCaptor = ArgumentCaptor.forClass(DeliveryReceipt.class);
        verify(revisionMapper).insert(revisionCaptor.capture());
        verify(receiptMapper).insert(receiptCaptor.capture());
        verify(eventService).recordRevisionSubmitted(eq(ORG), eq(PROJECT), eq(MILESTONE), eq("rev-2"), eq(USER),
                eq("CHANGES_REQUESTED"), eq("IN_REVIEW"), eq("req-87654321"), anyLong());

        DeliveryRevision saved = revisionCaptor.getValue();
        assertEquals(2, saved.getRevisionNo());
        assertEquals("修订后再次提交", saved.getSummary());
        assertEquals("首次冻结标准", saved.getCriteriaSnapshot());
        assertEquals("rev-2", response.getRevisionId());
        assertEquals(2, response.getRevisionNo());
        assertEquals("IN_REVIEW", response.getStatus());
        assertEquals(3, response.getLockVersion());
        assertEquals(DeliveryPayloadHasher.submitHash(PROJECT, MILESTONE, 2, "修订后再次提交",
                List.of("tmp-3")), receiptCaptor.getValue().getPayloadHash());
    }

    @Test
    void resubmitWithoutFrozenSnapshotFailsClosedWithoutWrites() {
        stubHappyPath("被改动的标准");
        milestone.setStatus("CHANGES_REQUESTED");
        milestone.setRevisionNo(1);
        milestone.setLockVersion(2);
        milestone.setCurrentRevisionId("rev-v1");
        when(revisionMapper.selectOne(any(DeliveryRevision.class))).thenReturn(null);
        DeliveryRevisionSubmitRequest resubmit = requestWith(MILESTONE, 2, "再次提交", List.of("tmp-1"),
                "req-87654321");

        assertThrows(IllegalStateException.class, () -> service.submitRevision(resubmit, USER, ORG));

        verify(extMilestoneMapper, never()).submitRevision(anyString(), anyString(), anyString(), anyString(),
                eq(2), eq(2), eq(1), anyString(), anyLong());
        verifyNoInteractions(receiptMapper, binder, eventService);
        verify(revisionMapper, never()).insert(any(DeliveryRevision.class));
    }

    @Test
    void submitRequiresAtLeastOneAvailableReviewer() {
        stubHappyPath("日期一致");
        when(memberMapper.select(any(DeliveryMember.class))).thenReturn(List.of(member(USER, "DELIVERER")));

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.reviewer_unavailable");

        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
        verify(extMilestoneMapper, never()).submitRevision(anyString(), anyString(), anyString(), anyString(),
                eq(0), eq(0), eq(0), anyString(), anyLong());
    }

    @Test
    void submitRejectsReviewerWhoIsNotInOrganizationOrCannotReadCustomer() {
        stubHappyPath("日期一致");
        when(accessService.isOrganizationUser("reviewer", ORG)).thenReturn(false);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.reviewer_unavailable");

        when(accessService.isOrganizationUser("reviewer", ORG)).thenReturn(true);
        when(accessService.isCustomerReadableForUser(customer, "reviewer", ORG)).thenReturn(false);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.CONFLICT, "delivery.conflict.reviewer_unavailable");

        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void duplicateReceiptKeyRollsBackAndReplaysFromNewTransaction() {
        stubHappyPath("日期一致");
        String payloadHash = DeliveryPayloadHasher.submitHash(PROJECT, MILESTONE, 0, "首次提交说明",
                List.of("tmp-1", "tmp-2"));
        DeliveryReceipt existing = receipt("rev-1", payloadHash);
        when(extReceiptMapper.selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID))
                .thenReturn(null, existing);
        when(receiptMapper.insert(any(DeliveryReceipt.class))).thenThrow(new DuplicateKeyException("duplicate"));
        when(revisionMapper.selectByPrimaryKey("rev-1")).thenReturn(revision("rev-1", MILESTONE, 1, 8000L));

        DeliveryRevisionSubmitResponse response = service.submitRevision(request(), USER, ORG);

        assertEquals(Boolean.TRUE, response.getReplayed());
        assertEquals("rev-1", response.getRevisionId());
        assertEquals(1, response.getRevisionNo());
        assertEquals(8000L, response.getSubmittedAt());
        assertEquals(2, transactionManager.beginCount());
        verify(extReceiptMapper, org.mockito.Mockito.times(2))
                .selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID);
        verify(binder).bind(any());
        verify(eventService).recordRevisionSubmitted(eq(ORG), eq(PROJECT), eq(MILESTONE), eq("rev-1"), eq(USER),
                eq("OPEN"), eq("IN_REVIEW"), eq(REQUEST_ID), anyLong());
    }

    @Test
    void duplicateReceiptKeyWithDifferentPayloadReturnsRequestConflict() {
        stubHappyPath("日期一致");
        String otherHash = DeliveryPayloadHasher.submitHash(PROJECT, MILESTONE, 0, "旧说明",
                List.of("tmp-1", "tmp-2"));
        when(extReceiptMapper.selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID))
                .thenReturn(null, receipt("rev-1", otherHash));
        when(receiptMapper.insert(any(DeliveryReceipt.class))).thenThrow(new DuplicateKeyException("duplicate"));

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.REQUEST_CONFLICT, "delivery.request.reused");

        assertEquals(2, transactionManager.beginCount());
    }

    @Test
    void duplicateKeyWithoutMatchingReceiptRethrowsOriginalException() {
        stubHappyPath("日期一致");
        when(receiptMapper.insert(any(DeliveryReceipt.class))).thenThrow(new DuplicateKeyException("duplicate"));

        DuplicateKeyException exception = assertThrows(DuplicateKeyException.class,
                () -> service.submitRevision(request(), USER, ORG));

        assertEquals("duplicate", exception.getMessage());
        assertEquals(2, transactionManager.beginCount());
    }

    @Test
    void boundaryLengthsForSummaryRequestIdAndFilesAreAccepted() {
        stubHappyPath("日期一致");
        String summary = "说".repeat(1000);
        String requestId = "r".repeat(64);
        List<String> fiveFiles = List.of("tmp-1", "tmp-2", "tmp-3", "tmp-4", "tmp-5");
        when(extReceiptMapper.selectByRequest(ORG, USER, "SUBMIT_REVISION", requestId)).thenReturn(null);
        when(extMilestoneMapper.submitRevision(eq(MILESTONE), eq(ORG), eq(PROJECT), eq("rev-1"), eq(1), eq(0),
                eq(0), eq(USER), anyLong())).thenReturn(1);
        idGenerator.when(IDGenerator::nextStr).thenReturn("rev-1", "receipt-1");
        when(binder.bind(any())).thenReturn(fiveFiles.stream()
                .map(id -> fileRow("att-" + id, id + ".pdf", 10L, "c".repeat(64)))
                .toList());

        DeliveryRevisionSubmitResponse response = service.submitRevision(
                requestWith(MILESTONE, 0, "  " + summary + "  ", fiveFiles, requestId), USER, ORG);

        assertEquals(5, response.getFiles().size());
        ArgumentCaptor<DeliveryRevision> captor = ArgumentCaptor.forClass(DeliveryRevision.class);
        verify(revisionMapper).insert(captor.capture());
        assertEquals(1000, captor.getValue().getSummary().length());
        assertEquals(summary, captor.getValue().getSummary());
    }

    @Test
    void tempFileValidationFailureIsRaisedAfterPermissionAndReceiptButBeforeMilestoneLock() {
        stubHappyPath("日期一致");
        GenericException expired = new GenericException(CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.expired");
        when(fileValidator.validate(eq(ORG), eq(USER), anyList())).thenThrow(expired);

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.expired");

        // 先完成权限与回执检查，再抛出锁前校验的失败原因，不锁里程碑、不写版本
        verify(extReceiptMapper).selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID);
        verify(fileValidator, never()).requireUnused(anyList());
        verify(extMilestoneMapper, never()).selectForUpdate(anyString(), anyString(), anyString());
        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
        assertEquals(1, transactionManager.beginCount());
    }

    @Test
    void replayTakesPrecedenceOverTempFileValidationFailure() {
        stubHappyPath("日期一致");
        GenericException expired = new GenericException(CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.expired");
        when(fileValidator.validate(eq(ORG), eq(USER), anyList())).thenThrow(expired);
        String payloadHash = DeliveryPayloadHasher.submitHash(PROJECT, MILESTONE, 0, "首次提交说明",
                List.of("tmp-1", "tmp-2"));
        when(extReceiptMapper.selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID))
                .thenReturn(receipt("rev-old", payloadHash));
        when(revisionMapper.selectByPrimaryKey("rev-old")).thenReturn(revision("rev-old", MILESTONE, 1, 9000L));

        DeliveryRevisionSubmitResponse response = service.submitRevision(request(), USER, ORG);

        assertEquals(Boolean.TRUE, response.getReplayed());
        assertEquals("rev-old", response.getRevisionId());
        assertEquals(1, response.getRevisionNo());
        verify(fileValidator, never()).requireUnused(anyList());
        verify(extMilestoneMapper, never()).selectForUpdate(anyString(), anyString(), anyString());
        verifyNoInteractions(binder, eventService, receiptMapper);
    }

    @Test
    void permissionFailureTakesPrecedenceOverTempFileValidationFailure() {
        stubHappyPath("日期一致");
        when(fileValidator.validate(eq(ORG), eq(USER), anyList()))
                .thenThrow(new GenericException(CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.expired"));
        when(accessService.requireDelivererAccess(project, USER, ORG))
                .thenThrow(new GenericException(CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible"));

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.FORBIDDEN, "delivery.resource.invisible");

        verifyNoInteractions(extReceiptMapper, revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void alreadyUsedTempFileIsRejectedBeforeMilestoneLock() {
        stubHappyPath("日期一致");
        doThrow(new GenericException(CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.already_used"))
                .when(fileValidator).requireUnused(anyList());

        assertError(() -> service.submitRevision(request(), USER, ORG),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.already_used");

        verify(extMilestoneMapper, never()).selectForUpdate(anyString(), anyString(), anyString());
        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
    }

    @Test
    void validatedFilesCountMismatchFailsClosedBeforeMilestoneLock() {
        stubHappyPath("日期一致");
        when(fileValidator.validate(eq(ORG), eq(USER), anyList())).thenReturn(List.of(validated("tmp-1")));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> service.submitRevision(request(), USER, ORG));

        assertEquals("validated revision files are required for submission", exception.getMessage());
        verify(fileValidator, never()).requireUnused(anyList());
        verify(extMilestoneMapper, never()).selectForUpdate(anyString(), anyString(), anyString());
        verifyNoInteractions(revisionMapper, receiptMapper, binder, eventService);
    }

    private void stubHappyPath(String criteria) {
        project = new DeliveryProject();
        project.setId(PROJECT);
        project.setCustomerId("cust-1");
        project.setOwnerId("owner");
        project.setStatus(DeliveryProjectStatus.ACTIVE.name());
        project.setLockVersion(0);
        project.setOrganizationId(ORG);

        milestone = new DeliveryMilestone();
        milestone.setId(MILESTONE);
        milestone.setProjectId(PROJECT);
        milestone.setTitle("招新海报 V1");
        milestone.setCriteria(criteria);
        milestone.setStatus("OPEN");
        milestone.setRevisionNo(0);
        milestone.setLockVersion(0);
        milestone.setOrganizationId(ORG);

        customer = new Customer();
        customer.setId("cust-1");
        customer.setOrganizationId(ORG);
        customer.setOwner("owner");
        customer.setInSharedPool(false);

        when(extMilestoneMapper.selectProjectId(MILESTONE, ORG)).thenReturn(PROJECT);
        when(extProjectMapper.selectForUpdate(PROJECT, ORG)).thenReturn(project);
        when(accessService.requireDelivererAccess(project, USER, ORG)).thenReturn(customer);
        when(extReceiptMapper.selectByRequest(ORG, USER, "SUBMIT_REVISION", REQUEST_ID)).thenReturn(null);
        when(extMilestoneMapper.selectForUpdate(MILESTONE, ORG, PROJECT)).thenReturn(milestone);
        when(memberMapper.select(any(DeliveryMember.class))).thenReturn(List.of(
                member(USER, "DELIVERER"), member("reviewer", "REVIEWER")));
        when(accessService.isOrganizationUser("reviewer", ORG)).thenReturn(true);
        when(accessService.isCustomerReadableForUser(customer, "reviewer", ORG)).thenReturn(true);
        when(extMilestoneMapper.submitRevision(eq(MILESTONE), eq(ORG), eq(PROJECT), eq("rev-1"), eq(1), eq(0),
                eq(0), eq(USER), anyLong())).thenReturn(1);
        idGenerator.when(IDGenerator::nextStr).thenReturn("rev-1", "receipt-1");
        when(binder.bind(any())).thenReturn(List.of(
                fileRow("att-1", "招新海报.pdf", 1024L, "a".repeat(64)),
                fileRow("att-2", "预览图.png", 2048L, "b".repeat(64))));
        when(fileValidator.validate(eq(ORG), eq(USER), anyList())).thenAnswer(invocation -> {
            List<String> ids = invocation.getArgument(2);
            return ids.stream()
                    .map(id -> new DeliveryRevisionFileValidator.ValidatedFile(id, id + ".pdf", 1024L,
                            "c".repeat(64)))
                    .toList();
        });
    }

    private DeliveryRevisionFileValidator.ValidatedFile validated(String tempId) {
        return new DeliveryRevisionFileValidator.ValidatedFile(tempId, tempId + ".pdf", 1024L,
                "c".repeat(64));
    }

    private DeliveryRevisionSubmitRequest request() {
        return requestWith(MILESTONE, 0, "  首次提交说明  ", List.of("tmp-1", "tmp-2"), REQUEST_ID);
    }

    private DeliveryRevisionSubmitRequest requestWith(String milestoneId, Integer expectedVersion, String summary,
            List<String> tempFileIds, String requestId) {
        DeliveryRevisionSubmitRequest request = new DeliveryRevisionSubmitRequest();
        request.setMilestoneId(milestoneId);
        request.setExpectedVersion(expectedVersion);
        request.setSummary(summary);
        request.setTempFileIds(tempFileIds == null ? null : new ArrayList<>(tempFileIds));
        request.setRequestId(requestId);
        return request;
    }

    private DeliveryRevision revision(String id, String milestoneId, int revisionNo, long submittedAt) {
        DeliveryRevision revision = new DeliveryRevision();
        revision.setId(id);
        revision.setMilestoneId(milestoneId);
        revision.setRevisionNo(revisionNo);
        revision.setSubmittedAt(submittedAt);
        revision.setOrganizationId(ORG);
        revision.setCriteriaSnapshot("首次冻结标准");
        return revision;
    }

    private DeliveryReceipt receipt(String resultRef, String payloadHash) {
        DeliveryReceipt receipt = new DeliveryReceipt();
        receipt.setId("receipt-old");
        receipt.setActorId(USER);
        receipt.setCommand("SUBMIT_REVISION");
        receipt.setRequestId(REQUEST_ID);
        receipt.setPayloadHash(payloadHash);
        receipt.setResultRef(resultRef);
        receipt.setOrganizationId(ORG);
        return receipt;
    }

    private DeliveryMember member(String userId, String role) {
        DeliveryMember member = new DeliveryMember();
        member.setUserId(userId);
        member.setRole(role);
        member.setOrganizationId(ORG);
        member.setProjectId(PROJECT);
        return member;
    }

    private DeliveryRevisionFile fileRow(String attachmentId, String fileName, long size, String sha256) {
        DeliveryRevisionFile file = new DeliveryRevisionFile();
        file.setAttachmentId(attachmentId);
        file.setFileName(fileName);
        file.setSize(size);
        file.setSha256(sha256);
        return file;
    }

    private void assertError(Executable executable, CrmHttpResultCode code, String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(code, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }

    /**
     * 记录式事务管理器：不连接数据库，仅记录开启次数与隔离级别，用于验证编程式事务边界。
     */
    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        private int beginCount;
        private Integer lastIsolation;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            beginCount++;
            lastIsolation = definition.getIsolationLevel();
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }

        int beginCount() {
            return beginCount;
        }

        Integer lastIsolation() {
            return lastIsolation;
        }
    }
}

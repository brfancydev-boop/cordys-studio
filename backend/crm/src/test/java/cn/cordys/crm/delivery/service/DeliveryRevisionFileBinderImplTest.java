package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;
import cn.cordys.crm.delivery.service.DeliveryRevisionFileBinder.BindCommand;
import cn.cordys.crm.delivery.service.DeliveryRevisionFileValidator.ValidatedFile;
import cn.cordys.crm.system.dto.request.UploadTransferRequest;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 版本附件绑定生产实现单测：调用 appendTemp 转正、按顺序写 delivery_revision_file、唯一键冲突转参数错误。
 */
@SuppressWarnings("unchecked")
class DeliveryRevisionFileBinderImplTest {

    private static final String ORG = "org";
    private static final String PROJECT = "proj-1";
    private static final String MILESTONE = "ms-1";
    private static final String REVISION = "rev-1";
    private static final String REQUEST_ID = "req-12345678";
    private static final String USER = "user";
    private static final long SUBMIT_TIME = 8000L;

    private final DeliveryRevisionFileBinderImpl binder = new DeliveryRevisionFileBinderImpl();
    private final AttachmentService attachmentService = mock(AttachmentService.class);
    private final BaseMapper<DeliveryRevisionFile> revisionFileMapper = mock(BaseMapper.class);
    private MockedStatic<Translator> translator;
    private MockedStatic<IDGenerator> idGenerator;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(binder, "attachmentService", attachmentService);
        ReflectionTestUtils.setField(binder, "revisionFileMapper", revisionFileMapper);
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
    void bindsTempFilesByAppendingThemToRevisionAndPersistsRowsInOrder() {
        ValidatedFile first = new ValidatedFile("tmp-1", "招新海报.pdf", 1024L, "a".repeat(64));
        ValidatedFile second = new ValidatedFile("tmp-2", "预览图.png", 2048L, "b".repeat(64));
        when(attachmentService.appendTemp(any(UploadTransferRequest.class)))
                .thenReturn(List.of("att-1", "att-2"));
        idGenerator.when(IDGenerator::nextStr).thenReturn("rf-1", "rf-2");

        List<DeliveryRevisionFile> rows = binder.bind(command(List.of("tmp-1", "tmp-2"), List.of(first, second)));

        ArgumentCaptor<UploadTransferRequest> transfer = ArgumentCaptor.forClass(UploadTransferRequest.class);
        verify(attachmentService).appendTemp(transfer.capture());
        assertEquals(ORG, transfer.getValue().getOrganizationId());
        assertEquals(REVISION, transfer.getValue().getResourceId());
        assertEquals(USER, transfer.getValue().getOperatorUserId());
        assertEquals(List.of("tmp-1", "tmp-2"), transfer.getValue().getTempFileIds());
        verify(attachmentService, never()).processTemp(any(UploadTransferRequest.class));
        verify(attachmentService, never()).delete(anyString());
        verify(attachmentService, never()).deleteForResourceCleanup(anyString());

        assertEquals(2, rows.size());
        assertRow(rows.get(0), "rf-1", "att-1", first);
        assertRow(rows.get(1), "rf-2", "att-2", second);

        InOrder order = inOrder(revisionFileMapper);
        order.verify(revisionFileMapper).insert(rows.get(0));
        order.verify(revisionFileMapper).insert(rows.get(1));
        verify(revisionFileMapper, times(2)).insert(any(DeliveryRevisionFile.class));
    }

    @Test
    void failsClosedWhenValidatedFilesDoNotMatchTempFileIds() {
        ValidatedFile onlyOne = new ValidatedFile("tmp-1", "a.pdf", 10L, "a".repeat(64));

        IllegalStateException empty = assertThrows(IllegalStateException.class,
                () -> binder.bind(command(List.of("tmp-1"), List.of())));
        assertEquals("validated revision files are required for binding", empty.getMessage());

        IllegalStateException mismatch = assertThrows(IllegalStateException.class,
                () -> binder.bind(command(List.of("tmp-1", "tmp-2"), List.of(onlyOne))));
        assertEquals("validated revision files are required for binding", mismatch.getMessage());

        verifyNoInteractions(attachmentService, revisionFileMapper);
    }

    @Test
    void rejectsValidatedFilesThatAreOutOfOrderWithoutPersisting() {
        ValidatedFile first = new ValidatedFile("tmp-1", "a.pdf", 10L, "a".repeat(64));
        ValidatedFile second = new ValidatedFile("tmp-2", "b.png", 20L, "b".repeat(64));
        when(attachmentService.appendTemp(any(UploadTransferRequest.class)))
                .thenReturn(List.of("att-1", "att-2"));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> binder.bind(command(List.of("tmp-1", "tmp-2"), List.of(second, first))));

        assertEquals("validated revision files are out of order", exception.getMessage());
        verifyNoInteractions(revisionFileMapper);
    }

    @Test
    void convertsAppendTempIntegrityViolationToAlreadyUsedParamError() {
        ValidatedFile file = new ValidatedFile("tmp-1", "a.pdf", 10L, "a".repeat(64));
        when(attachmentService.appendTemp(any(UploadTransferRequest.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        assertError(() -> binder.bind(command(List.of("tmp-1"), List.of(file))),
                "delivery.file.already_used");

        verifyNoInteractions(revisionFileMapper);
    }

    @Test
    void failsWhenAppendTempReturnsUnexpectedFileCount() {
        ValidatedFile first = new ValidatedFile("tmp-1", "a.pdf", 10L, "a".repeat(64));
        ValidatedFile second = new ValidatedFile("tmp-2", "b.png", 20L, "b".repeat(64));
        BindCommand command = command(List.of("tmp-1", "tmp-2"), List.of(first, second));
        when(attachmentService.appendTemp(any(UploadTransferRequest.class))).thenReturn(List.of("att-1"));

        IllegalStateException shortList = assertThrows(IllegalStateException.class, () -> binder.bind(command));
        assertEquals("attachment append returned an unexpected file count", shortList.getMessage());

        when(attachmentService.appendTemp(any(UploadTransferRequest.class))).thenReturn(null);
        IllegalStateException nullList = assertThrows(IllegalStateException.class, () -> binder.bind(command));
        assertEquals("attachment append returned an unexpected file count", nullList.getMessage());

        verifyNoInteractions(revisionFileMapper);
    }

    @Test
    void convertsRevisionFileIntegrityViolationToAlreadyUsedAndStopsInserting() {
        ValidatedFile first = new ValidatedFile("tmp-1", "a.pdf", 10L, "a".repeat(64));
        ValidatedFile second = new ValidatedFile("tmp-2", "b.png", 20L, "b".repeat(64));
        when(attachmentService.appendTemp(any(UploadTransferRequest.class)))
                .thenReturn(List.of("att-1", "att-2"));
        idGenerator.when(IDGenerator::nextStr).thenReturn("rf-1", "rf-2");
        when(revisionFileMapper.insert(any(DeliveryRevisionFile.class)))
                .thenReturn(1)
                .thenThrow(new DataIntegrityViolationException("uk_source_temp_id"));

        assertError(() -> binder.bind(command(List.of("tmp-1", "tmp-2"), List.of(first, second))),
                "delivery.file.already_used");

        verify(revisionFileMapper, times(2)).insert(any(DeliveryRevisionFile.class));
    }

    private void assertRow(DeliveryRevisionFile row, String id, String attachmentId, ValidatedFile metadata) {
        assertEquals(id, row.getId());
        assertEquals(REVISION, row.getRevisionId());
        assertEquals(attachmentId, row.getAttachmentId());
        assertEquals(metadata.tempFileId(), row.getSourceTempId());
        assertEquals(metadata.fileName(), row.getFileName());
        assertEquals(metadata.size(), row.getSize());
        assertEquals(metadata.sha256(), row.getSha256());
        assertEquals(ORG, row.getOrganizationId());
        assertEquals(SUBMIT_TIME, row.getCreateTime());
        assertEquals(SUBMIT_TIME, row.getUpdateTime());
        assertEquals(USER, row.getCreateUser());
        assertEquals(USER, row.getUpdateUser());
    }

    private BindCommand command(List<String> tempFileIds, List<ValidatedFile> files) {
        return new BindCommand(ORG, PROJECT, MILESTONE, REVISION, REQUEST_ID, USER, tempFileIds,
                SUBMIT_TIME, files);
    }

    private void assertError(Executable executable, String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(CrmHttpResultCode.VALIDATE_FAILED, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }
}

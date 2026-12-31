package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.delivery.constants.DeliveryConstants;
import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.FileCommonService;
import cn.cordys.file.engine.DefaultRepositoryDir;
import cn.cordys.file.engine.FileRequest;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 交付版本附件临时文件校验器单测：归属/有效期、存在性、扩展名与文件头、大小上限、已转正与已使用拦截。
 */
@SuppressWarnings("unchecked")
class DeliveryRevisionFileValidatorTest {

    private static final String ORG = "org";
    private static final String USER = "user";
    private static final byte[] PDF_BYTES = "%PDF-1.4 sample".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG_BYTES = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02};

    private final DeliveryRevisionFileValidator validator = new DeliveryRevisionFileValidator();
    private final AttachmentService attachmentService = mock(AttachmentService.class);
    private final FileCommonService fileCommonService = mock(FileCommonService.class);
    private final BaseMapper<Attachment> attachmentMapper = mock(BaseMapper.class);
    private final BaseMapper<DeliveryRevisionFile> revisionFileMapper = mock(BaseMapper.class);
    private MockedStatic<Translator> translator;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(validator, "attachmentService", attachmentService);
        ReflectionTestUtils.setField(validator, "fileCommonService", fileCommonService);
        ReflectionTestUtils.setField(validator, "attachmentMapper", attachmentMapper);
        ReflectionTestUtils.setField(validator, "revisionFileMapper", revisionFileMapper);
        translator = mockStatic(Translator.class);
        translator.when(() -> Translator.get(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        translator.close();
    }

    @Test
    void rejectsBlankIdentityOrEmptyFileListAsParamError() {
        assertError(() -> validator.validate(null, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_required");
        assertError(() -> validator.validate(ORG, "  ", List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_required");
        assertError(() -> validator.validate(ORG, USER, null),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_required");
        assertError(() -> validator.validate(ORG, USER, List.of()),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.files_required");

        verifyNoInteractions(attachmentMapper, attachmentService, fileCommonService);
        assertThrows(cn.cordys.common.exception.GenericException.class, () -> validator.validate(ORG, USER, null));
    }

    @Test
    void rejectsAlreadyPromotedAttachmentIdBeforeOwnershipLookup() {
        Attachment promoted = new Attachment();
        promoted.setId("tmp-1");
        when(attachmentMapper.selectByPrimaryKey("tmp-1")).thenReturn(promoted);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.already_used");

        verifyNoInteractions(attachmentService, fileCommonService);
    }

    @Test
    void rejectsTempFileWithoutOwnerAsExpired() {
        when(attachmentService.getTemporaryOwner("tmp-1")).thenReturn(null);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.expired");

        verifyNoInteractions(fileCommonService);
    }

    @Test
    void rejectsTempFileOwnedByAnotherUserOrOrganization() {
        when(attachmentService.getTemporaryOwner("tmp-1")).thenReturn("org:other-user");
        when(attachmentService.getTemporaryOwner("tmp-2")).thenReturn("other-org:user");

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.FORBIDDEN, "delivery.file.forbidden");
        assertError(() -> validator.validate(ORG, USER, List.of("tmp-2")),
                CrmHttpResultCode.FORBIDDEN, "delivery.file.forbidden");

        verifyNoInteractions(fileCommonService);
    }

    @Test
    void rejectsMissingOrEmptyTempFolderAsExpired() throws IOException {
        when(attachmentService.getTemporaryOwner("tmp-1")).thenReturn(ORG + ":" + USER);
        when(fileCommonService.getFolderFiles(any(FileRequest.class))).thenReturn(null, List.of());

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.expired");

        // 目录中只有子目录、没有文件也被视为不存在
        Path directory = Files.createDirectories(tempDir.resolve("nested"));
        when(fileCommonService.getFolderFiles(any(FileRequest.class))).thenReturn(List.of(directory.toFile()));

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.expired");
    }

    @Test
    void rejectsUnsupportedOrMissingExtensionBeforeReadingContent() throws IOException {
        File txt = writeTempFile("tmp-1", "note.txt", "content".getBytes(StandardCharsets.UTF_8));
        stubTemp("tmp-1", txt);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.invalid");

        File noExtension = writeTempFile("tmp-2", "README", PDF_BYTES);
        stubTemp("tmp-2", noExtension);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-2")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.invalid");
    }

    @Test
    void rejectsEmptyFileAsInvalid() throws IOException {
        File empty = writeTempFile("tmp-1", "empty.pdf", new byte[0]);
        stubTemp("tmp-1", empty);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.invalid");
    }

    @Test
    void rejectsSingleFileOverTwentyMegabytes() {
        File oversized = mock(File.class);
        when(oversized.getName()).thenReturn("large.pdf");
        when(oversized.isFile()).thenReturn(true);
        when(oversized.length()).thenReturn(DeliveryConstants.MAX_FILE_SIZE_BYTES + 1);
        stubTemp("tmp-1", oversized);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.too_large");
    }

    @Test
    void rejectsTotalSizeOverFortyMegabytes() {
        File first = mock(File.class);
        when(first.getName()).thenReturn("a.pdf");
        when(first.isFile()).thenReturn(true);
        when(first.length()).thenReturn(DeliveryConstants.MAX_FILE_SIZE_BYTES);
        File second = mock(File.class);
        when(second.getName()).thenReturn("b.pdf");
        when(second.isFile()).thenReturn(true);
        when(second.length()).thenReturn(DeliveryConstants.MAX_FILE_SIZE_BYTES);
        File third = mock(File.class);
        when(third.getName()).thenReturn("c.pdf");
        when(third.isFile()).thenReturn(true);
        when(third.length()).thenReturn(1L);
        stubTemp("tmp-1", first);
        stubTemp("tmp-2", second);
        stubTemp("tmp-3", third);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1", "tmp-2", "tmp-3")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.files.total_too_large");
    }

    @Test
    void rejectsContentWhoseMagicDoesNotMatchExtension() throws IOException {
        File fakePdf = writeTempFile("tmp-1", "fake.pdf", "not a pdf".getBytes(StandardCharsets.UTF_8));
        stubTemp("tmp-1", fakePdf);
        File fakePng = writeTempFile("tmp-2", "fake.png", PDF_BYTES);
        stubTemp("tmp-2", fakePng);
        File uppercasePdf = writeTempFile("tmp-3", "UPPER.PDF", "plain".getBytes(StandardCharsets.UTF_8));
        stubTemp("tmp-3", uppercasePdf);

        assertError(() -> validator.validate(ORG, USER, List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.invalid");
        assertError(() -> validator.validate(ORG, USER, List.of("tmp-2")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.invalid");
        assertError(() -> validator.validate(ORG, USER, List.of("tmp-3")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.invalid");
    }

    @Test
    void validatesPdfAndPngInInputOrderWithMetadataAndTempFolderRequest() throws IOException {
        File pdf = writeTempFile("tmp-1", "招新海报.PDF", PDF_BYTES);
        File png = writeTempFile("tmp-2", "preview.png", PNG_BYTES);
        stubTemp("tmp-1", pdf);
        stubTemp("tmp-2", png);

        List<DeliveryRevisionFileValidator.ValidatedFile> result =
                validator.validate(ORG, USER, List.of("tmp-1", "tmp-2"));

        assertEquals(2, result.size());
        assertEquals(new DeliveryRevisionFileValidator.ValidatedFile("tmp-1", "招新海报.PDF",
                PDF_BYTES.length, DeliveryPayloadHasher.sha256Hex(PDF_BYTES)), result.get(0));
        assertEquals(new DeliveryRevisionFileValidator.ValidatedFile("tmp-2", "preview.png",
                PNG_BYTES.length, DeliveryPayloadHasher.sha256Hex(PNG_BYTES)), result.get(1));

        ArgumentCaptor<FileRequest> requests = ArgumentCaptor.forClass(FileRequest.class);
        verify(fileCommonService, org.mockito.Mockito.times(2)).getFolderFiles(requests.capture());
        assertEquals(DefaultRepositoryDir.getTempFileDir("tmp-1"), requests.getAllValues().get(0).getFolder());
        assertEquals("LOCAL", requests.getAllValues().get(0).getStorage());
        assertEquals(DefaultRepositoryDir.getTempFileDir("tmp-2"), requests.getAllValues().get(1).getFolder());
    }

    @Test
    void requireUnusedAcceptsEmptyListWithoutQueries() {
        validator.requireUnused(null);
        validator.requireUnused(List.of());

        verifyNoInteractions(attachmentMapper, revisionFileMapper);
    }

    @Test
    void requireUnusedRejectsPromotedAttachmentId() {
        Attachment promoted = new Attachment();
        promoted.setId("tmp-1");
        when(attachmentMapper.selectByPrimaryKey("tmp-1")).thenReturn(promoted);

        assertError(() -> validator.requireUnused(List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.already_used");

        verify(revisionFileMapper, never()).countByExample(any(DeliveryRevisionFile.class));
    }

    @Test
    void requireUnusedRejectsTempFileReferencedByHistoricalRevision() {
        when(attachmentMapper.selectByPrimaryKey("tmp-1")).thenReturn(null);
        when(revisionFileMapper.countByExample(any(DeliveryRevisionFile.class))).thenReturn(1L);

        assertError(() -> validator.requireUnused(List.of("tmp-1")),
                CrmHttpResultCode.VALIDATE_FAILED, "delivery.file.already_used");

        ArgumentCaptor<DeliveryRevisionFile> example = ArgumentCaptor.forClass(DeliveryRevisionFile.class);
        verify(revisionFileMapper).countByExample(example.capture());
        assertEquals("tmp-1", example.getValue().getSourceTempId());
    }

    @Test
    void requireUnusedAcceptsTempFileNotReferencedYet() {
        when(attachmentMapper.selectByPrimaryKey("tmp-1")).thenReturn(null);
        when(attachmentMapper.selectByPrimaryKey("tmp-2")).thenReturn(null);
        when(revisionFileMapper.countByExample(any(DeliveryRevisionFile.class))).thenReturn(0L);

        validator.requireUnused(List.of("tmp-1", "tmp-2"));

        verify(revisionFileMapper, org.mockito.Mockito.times(2)).countByExample(any(DeliveryRevisionFile.class));
    }

    private void stubTemp(String tempId, File file) {
        when(attachmentService.getTemporaryOwner(tempId)).thenReturn(ORG + ":" + USER);
        when(fileCommonService.getFolderFiles(argThat(request -> request != null
                && DefaultRepositoryDir.getTempFileDir(tempId).equals(request.getFolder())))).thenReturn(List.of(file));
    }

    private File writeTempFile(String tempId, String fileName, byte[] content) throws IOException {
        Path folder = Files.createDirectories(tempDir.resolve(tempId));
        Path file = folder.resolve(fileName);
        Files.write(file, content);
        return file.toFile();
    }

    private void assertError(Executable executable, CrmHttpResultCode code, String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(code, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }
}

package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.delivery.constants.DeliveryConstants;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.FileCommonService;
import cn.cordys.file.engine.DefaultRepositoryDir;
import cn.cordys.file.engine.FileRequest;
import cn.cordys.file.engine.StorageType;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 交付版本附件的临时文件校验器。
 * <p>
 * 在提交命令锁前校验：临时文件属于当前组织与操作者且未过期、文件存在、扩展名与文件头均为 PDF/PNG、
 * 单文件不超过 20MB、单版本合计不超过 40MB，并计算文件名、大小与 SHA-256；已转正附件 ID 不能作为临时文件。
 * 已使用过的 {@code source_temp_id} 在事务内、回执未命中后校验，避免同请求重放因文件已使用而被误拒。
 */
@Service
public class DeliveryRevisionFileValidator {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "png");
    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    @Resource
    private AttachmentService attachmentService;
    @Resource
    private FileCommonService fileCommonService;
    @Resource
    private BaseMapper<Attachment> attachmentMapper;
    @Resource
    private BaseMapper<DeliveryRevisionFile> revisionFileMapper;

    /**
     * 校验本次提交的临时文件并返回用于绑定与核对的元数据。
     *
     * @param organizationId 组织ID
     * @param operatorId     操作人ID
     * @param tempFileIds    临时文件ID清单（已去重且保持输入顺序）
     * @return 与输入顺序一致的临时文件元数据
     */
    public List<ValidatedFile> validate(String organizationId, String operatorId, List<String> tempFileIds) {
        if (StringUtils.isAnyBlank(organizationId, operatorId) || tempFileIds == null || tempFileIds.isEmpty()) {
            throw DeliveryErrors.invalidParam("delivery.param.files_required");
        }
        List<PendingFile> pendingFiles = new ArrayList<>(tempFileIds.size());
        long totalSize = 0L;
        String owner = organizationId + ":" + operatorId;
        for (String tempFileId : tempFileIds) {
            if (attachmentMapper.selectByPrimaryKey(tempFileId) != null) {
                throw DeliveryErrors.invalidParam("delivery.file.already_used");
            }
            String tempOwner = attachmentService.getTemporaryOwner(tempFileId);
            if (tempOwner == null) {
                throw DeliveryErrors.invalidParam("delivery.file.expired");
            }
            if (!owner.equals(tempOwner)) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("delivery.file.forbidden"));
            }
            File tempFile = findTempFile(tempFileId);
            if (tempFile == null) {
                throw DeliveryErrors.invalidParam("delivery.file.expired");
            }
            String extension = extensionOf(tempFile.getName());
            if (!ALLOWED_EXTENSIONS.contains(extension)) {
                throw DeliveryErrors.invalidParam("delivery.file.invalid");
            }
            long size = tempFile.length();
            if (size <= 0L) {
                throw DeliveryErrors.invalidParam("delivery.file.invalid");
            }
            if (size > DeliveryConstants.MAX_FILE_SIZE_BYTES) {
                throw DeliveryErrors.invalidParam("delivery.file.too_large");
            }
            totalSize += size;
            if (totalSize > DeliveryConstants.MAX_TOTAL_FILE_SIZE_BYTES) {
                throw DeliveryErrors.invalidParam("delivery.files.total_too_large");
            }
            pendingFiles.add(new PendingFile(tempFileId, tempFile, extension, size));
        }

        List<ValidatedFile> validated = new ArrayList<>(pendingFiles.size());
        for (PendingFile pending : pendingFiles) {
            byte[] content;
            try {
                content = Files.readAllBytes(pending.file().toPath());
            } catch (IOException e) {
                throw DeliveryErrors.invalidParam("delivery.file.expired");
            }
            if (content.length <= 0 || content.length > DeliveryConstants.MAX_FILE_SIZE_BYTES
                    || !matchesMagic(pending.extension(), content)) {
                throw DeliveryErrors.invalidParam("delivery.file.invalid");
            }
            validated.add(new ValidatedFile(pending.tempFileId(), pending.file().getName(), content.length,
                    DeliveryPayloadHasher.sha256Hex(content)));
        }
        return validated;
    }

    /**
     * 校验临时文件ID未被历史版本使用且不是已转正附件ID。必须在提交事务内、回执未命中后执行，
     * 保证同请求重放不受影响且不同请求不能复用同一临时文件。
     *
     * @param tempFileIds 临时文件ID清单
     */
    public void requireUnused(List<String> tempFileIds) {
        if (tempFileIds == null || tempFileIds.isEmpty()) {
            return;
        }
        for (String tempFileId : tempFileIds) {
            if (attachmentMapper.selectByPrimaryKey(tempFileId) != null) {
                throw DeliveryErrors.invalidParam("delivery.file.already_used");
            }
            DeliveryRevisionFile example = new DeliveryRevisionFile();
            example.setSourceTempId(tempFileId);
            Long used = revisionFileMapper.countByExample(example);
            if (used != null && used > 0) {
                throw DeliveryErrors.invalidParam("delivery.file.already_used");
            }
        }
    }

    private File findTempFile(String tempFileId) {
        FileRequest request = new FileRequest(DefaultRepositoryDir.getTempFileDir(tempFileId),
                StorageType.LOCAL.name(), null);
        List<File> folderFiles = fileCommonService.getFolderFiles(request);
        if (folderFiles == null || folderFiles.isEmpty()) {
            return null;
        }
        return folderFiles.stream().filter(File::isFile).findFirst().orElse(null);
    }

    private String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int index = fileName.lastIndexOf('.');
        if (index < 0 || index == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(index + 1).toLowerCase(Locale.ROOT);
    }

    private boolean matchesMagic(String extension, byte[] content) {
        if ("pdf".equals(extension)) {
            return startsWith(content, PDF_MAGIC);
        }
        if ("png".equals(extension)) {
            return startsWith(content, PNG_MAGIC);
        }
        return false;
    }

    private boolean startsWith(byte[] content, byte[] prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (content[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * 校验通过的临时文件元数据。
     *
     * @param tempFileId 临时文件ID
     * @param fileName   原始文件名
     * @param size       文件大小（字节）
     * @param sha256     文件内容 SHA-256
     */
    public record ValidatedFile(String tempFileId, String fileName, long size, String sha256) {
    }

    private record PendingFile(String tempFileId, File file, String extension, long size) {
    }
}

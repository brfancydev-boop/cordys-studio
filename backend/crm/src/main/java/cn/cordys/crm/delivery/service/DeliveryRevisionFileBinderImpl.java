package cn.cordys.crm.delivery.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;
import cn.cordys.crm.delivery.service.DeliveryRevisionFileValidator.ValidatedFile;
import cn.cordys.crm.system.dto.request.UploadTransferRequest;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 交付版本附件绑定生产实现。
 * <p>
 * 在提交事务内调用 {@link AttachmentService#appendTemp} 将临时文件转存为版本独立正式附件
 * （{@code sys_attachment.resource_id = revisionId}，按输入顺序返回新附件ID），再写入
 * {@code delivery_revision_file}。不使用 {@code processTemp}，不暴露附件删除/清理路径；
 * 唯一键冲突转换为「文件已被使用」参数错误，其他异常由调用方事务整体回滚。
 */
@Service
public class DeliveryRevisionFileBinderImpl implements DeliveryRevisionFileBinder {

    @Resource
    private AttachmentService attachmentService;
    @Resource
    private BaseMapper<DeliveryRevisionFile> revisionFileMapper;

    @Override
    public List<DeliveryRevisionFile> bind(BindCommand command) {
        List<ValidatedFile> validatedFiles = command.files();
        if (validatedFiles == null || validatedFiles.size() != command.tempFileIds().size()) {
            throw new IllegalStateException("validated revision files are required for binding");
        }
        List<String> attachmentIds;
        try {
            attachmentIds = attachmentService.appendTemp(new UploadTransferRequest(command.organizationId(),
                    command.revisionId(), command.operatorId(), command.tempFileIds()));
        } catch (DataIntegrityViolationException e) {
            throw DeliveryErrors.invalidParam("delivery.file.already_used");
        }
        if (attachmentIds == null || attachmentIds.size() != command.tempFileIds().size()) {
            throw new IllegalStateException("attachment append returned an unexpected file count");
        }
        List<DeliveryRevisionFile> rows = new ArrayList<>(validatedFiles.size());
        for (int i = 0; i < validatedFiles.size(); i++) {
            ValidatedFile metadata = validatedFiles.get(i);
            if (!metadata.tempFileId().equals(command.tempFileIds().get(i))) {
                throw new IllegalStateException("validated revision files are out of order");
            }
            DeliveryRevisionFile row = new DeliveryRevisionFile();
            row.setId(IDGenerator.nextStr());
            row.setRevisionId(command.revisionId());
            row.setAttachmentId(attachmentIds.get(i));
            row.setSourceTempId(metadata.tempFileId());
            row.setFileName(metadata.fileName());
            row.setSize(metadata.size());
            row.setSha256(metadata.sha256());
            row.setOrganizationId(command.organizationId());
            row.setCreateTime(command.submitTime());
            row.setUpdateTime(command.submitTime());
            row.setCreateUser(command.operatorId());
            row.setUpdateUser(command.operatorId());
            try {
                revisionFileMapper.insert(row);
            } catch (DataIntegrityViolationException e) {
                // uk_source_temp_id / uk_attachment_id 兜底：并发或历史已使用同一临时文件时整体回滚
                throw DeliveryErrors.invalidParam("delivery.file.already_used");
            }
            rows.add(row);
        }
        return rows;
    }
}

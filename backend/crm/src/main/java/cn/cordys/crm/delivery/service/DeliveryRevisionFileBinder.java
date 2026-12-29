package cn.cordys.crm.delivery.service;

import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;

import java.util.List;

/**
 * 版本附件绑定端口。
 * <p>
 * 实现负责在调用方提交事务内，把本次新上传的临时文件转存为版本独立正式附件并写入
 * {@code delivery_revision_file}；任一步失败抛出异常，由调用方事务整体回滚。
 * W04.2 仅提供服务层提交命令与测试夹具，不提供生产实现也不开放无附件提交入口；
 * W04.3 接入临时上传与正式绑定后由生产实现替换。
 */
public interface DeliveryRevisionFileBinder {

    /**
     * 为版本绑定附件。必须在调用方的提交事务内执行。
     *
     * @param command 绑定参数
     * @return 已写入的版本附件记录（含附件ID、文件名、大小、SHA-256），顺序与 tempFileIds 一致
     */
    List<DeliveryRevisionFile> bind(BindCommand command);

    /**
     * 版本附件绑定参数。
     *
     * @param organizationId 组织ID
     * @param projectId      项目ID
     * @param milestoneId    里程碑ID
     * @param revisionId     新版本ID（正式附件 resource_id）
     * @param requestId      客户端请求号（用于失败残留对账）
     * @param operatorId     操作者（提交人）ID
     * @param tempFileIds    本次临时文件ID清单（规范化后的输入顺序）
     * @param submitTime     提交时间（毫秒时间戳）
     */
    record BindCommand(String organizationId, String projectId, String milestoneId, String revisionId,
            String requestId, String operatorId, List<String> tempFileIds, long submitTime) {

        public BindCommand {
            tempFileIds = tempFileIds == null ? List.of() : List.copyOf(tempFileIds);
        }
    }
}

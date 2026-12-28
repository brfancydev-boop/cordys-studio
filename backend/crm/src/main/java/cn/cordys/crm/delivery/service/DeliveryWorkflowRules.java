package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.delivery.constants.DeliveryErrors;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneCommand;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import org.apache.commons.lang3.StringUtils;

import java.util.Collection;

/**
 * 交付工作流纯规则：里程碑状态迁移、首次提交冻结验收标准、里程碑编辑与归档前置条件、禁止自验。
 * <p>
 * 规则不访问数据库、不读写锁版本，供提交/验收/归档命令在锁定项目行并重新读取事实后调用；
 * 所有拒绝统一抛出带 HTTP 语义与国际化键的业务异常，便于表驱动单测锁定非法操作。
 */
public final class DeliveryWorkflowRules {

    private DeliveryWorkflowRules() {
    }

    /**
     * 归档后项目只读：任何写命令在状态迁移前一律返回 409 项目已归档。
     *
     * @param projectStatus 项目当前状态
     */
    public static void requireProjectWritable(DeliveryProjectStatus projectStatus) {
        if (projectStatus != DeliveryProjectStatus.ACTIVE) {
            throw DeliveryErrors.conflict("delivery.conflict.project_closed");
        }
    }

    /**
     * 计算里程碑在指定命令执行后的状态；当前状态不允许该命令时抛出 409。
     * <p>
     * 判定顺序：项目是否可写 → 里程碑是否已通过（ACCEPTED）→ 命令是否匹配当前状态。
     * 不校验 expectedVersion 与当前版本号，调用方应在调用本方法前完成版本校验。
     *
     * @param projectStatus   项目当前状态
     * @param milestoneStatus 里程碑当前状态
     * @param command         待执行的里程碑命令
     * @return 执行后的里程碑状态
     */
    public static DeliveryMilestoneStatus transition(DeliveryProjectStatus projectStatus,
            DeliveryMilestoneStatus milestoneStatus, DeliveryMilestoneCommand command) {
        requireProjectWritable(projectStatus);
        if (milestoneStatus == null || command == null) {
            throw new IllegalArgumentException("milestone status and command are required");
        }
        if (milestoneStatus == DeliveryMilestoneStatus.ACCEPTED) {
            throw DeliveryErrors.conflict("delivery.conflict.milestone_closed");
        }
        return switch (command) {
            case SUBMIT -> {
                if (milestoneStatus != DeliveryMilestoneStatus.OPEN
                        && milestoneStatus != DeliveryMilestoneStatus.CHANGES_REQUESTED) {
                    throw DeliveryErrors.conflict("delivery.conflict.revision_changed");
                }
                yield DeliveryMilestoneStatus.IN_REVIEW;
            }
            case REJECT -> {
                if (milestoneStatus != DeliveryMilestoneStatus.IN_REVIEW) {
                    throw DeliveryErrors.conflict("delivery.conflict.revision_changed");
                }
                yield DeliveryMilestoneStatus.CHANGES_REQUESTED;
            }
            case APPROVE -> {
                if (milestoneStatus != DeliveryMilestoneStatus.IN_REVIEW) {
                    throw DeliveryErrors.conflict("delivery.conflict.revision_changed");
                }
                yield DeliveryMilestoneStatus.ACCEPTED;
            }
        };
    }

    /**
     * 校验请求携带的 expectedVersion 与当前锁版本一致，过期或并发抢先时返回 409 页面数据已过期。
     *
     * @param currentLockVersion 当前锁版本
     * @param expectedVersion    请求期望的锁版本
     */
    public static void requireExpectedVersion(int currentLockVersion, int expectedVersion) {
        if (currentLockVersion != expectedVersion) {
            throw DeliveryErrors.conflict("delivery.conflict.version_stale");
        }
    }

    /**
     * 校验里程碑是否仍可编辑标题与验收标准：仅项目 ACTIVE 且里程碑 OPEN、尚未生成任何版本（revision_no=0）时允许。
     *
     * @param projectStatus   项目当前状态
     * @param milestoneStatus 里程碑当前状态
     * @param revisionNo      里程碑已生成的最高版本序号
     */
    public static void requireMilestoneEditable(DeliveryProjectStatus projectStatus,
            DeliveryMilestoneStatus milestoneStatus, int revisionNo) {
        requireProjectWritable(projectStatus);
        if (milestoneStatus == DeliveryMilestoneStatus.ACCEPTED) {
            throw DeliveryErrors.conflict("delivery.conflict.milestone_closed");
        }
        // 首次提交后标题与标准冻结，任何非 OPEN 或已生成版本的编辑一律视为页面过期
        if (milestoneStatus != DeliveryMilestoneStatus.OPEN || revisionNo != 0) {
            throw DeliveryErrors.conflict("delivery.conflict.revision_changed");
        }
    }

    /**
     * 解析本次提交应写入版本的验收标准快照。
     * <p>
     * 首次提交（revision_no=0）使用里程碑当前标准（去首尾空白，不允许为空）并从此冻结；
     * 后续版本只沿用已冻结快照，忽略里程碑上可能被改动的标准，保证所有版本看到同一套验收依据。
     *
     * @param milestoneRevisionNo 里程碑已生成的最高版本序号（首次提交前为 0）
     * @param milestoneCriteria   里程碑当前验收标准
     * @param frozenSnapshot      上一版本已冻结的验收标准快照（首次提交时为 null）
     * @return 本次版本使用的验收标准快照
     * @throws IllegalStateException 非首次提交但缺少已冻结快照时抛出（数据不一致，不应继续提交）
     */
    public static String resolveCriteriaSnapshot(int milestoneRevisionNo, String milestoneCriteria,
            String frozenSnapshot) {
        if (milestoneRevisionNo == 0) {
            String criteria = StringUtils.trimToEmpty(milestoneCriteria);
            if (criteria.isEmpty()) {
                throw DeliveryErrors.invalidParam("delivery.param.criteria_required");
            }
            return criteria;
        }
        if (StringUtils.isBlank(frozenSnapshot)) {
            throw new IllegalStateException("frozen criteria snapshot is missing");
        }
        return frozenSnapshot;
    }

    /**
     * 计算本次提交生成的版本序号：首次提交为 V1，其后在最高版本序号上递增。
     *
     * @param currentRevisionNo 里程碑已生成的最高版本序号
     * @return 新版本序号
     */
    public static int nextRevisionNo(int currentRevisionNo) {
        if (currentRevisionNo < 0) {
            throw new IllegalStateException("milestone revision_no must not be negative");
        }
        return currentRevisionNo + 1;
    }

    /**
     * 校验项目是否可归档：项目 ACTIVE，且至少存在一个里程碑、全部里程碑均已通过验收。
     *
     * @param projectStatus     项目当前状态
     * @param milestoneStatuses 项目下全部里程碑状态
     */
    public static void requireArchivable(DeliveryProjectStatus projectStatus,
            Collection<DeliveryMilestoneStatus> milestoneStatuses) {
        requireProjectWritable(projectStatus);
        if (milestoneStatuses == null || milestoneStatuses.isEmpty()
                || milestoneStatuses.stream().anyMatch(status -> status != DeliveryMilestoneStatus.ACCEPTED)) {
            throw DeliveryErrors.conflict("delivery.conflict.milestones_pending");
        }
    }

    /**
     * 禁止自验：验收人不能是该版本的提交人，即使其后来被调整为验收人也不例外。
     *
     * @param reviewerId  当前验收人ID
     * @param submittedBy 待审版本的提交人ID
     */
    public static void requireNotSelfReview(String reviewerId, String submittedBy) {
        if (reviewerId != null && reviewerId.equals(submittedBy)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("delivery.self_review.forbidden"));
        }
    }
}

package cn.cordys.crm.delivery.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneCommand;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

/**
 * 交付工作流规则的表驱动单测：锁定里程碑状态迁移矩阵、首次提交冻结验收标准、编辑/归档前置条件与非法操作。
 */
class DeliveryWorkflowRulesTest {

    private static final DeliveryProjectStatus ACTIVE = DeliveryProjectStatus.ACTIVE;
    private static final DeliveryProjectStatus ARCHIVED = DeliveryProjectStatus.ARCHIVED;
    private static final DeliveryMilestoneStatus OPEN = DeliveryMilestoneStatus.OPEN;
    private static final DeliveryMilestoneStatus IN_REVIEW = DeliveryMilestoneStatus.IN_REVIEW;
    private static final DeliveryMilestoneStatus CHANGES_REQUESTED = DeliveryMilestoneStatus.CHANGES_REQUESTED;
    private static final DeliveryMilestoneStatus ACCEPTED = DeliveryMilestoneStatus.ACCEPTED;

    private MockedStatic<Translator> translator;

    @BeforeEach
    void setUp() {
        translator = mockStatic(Translator.class);
        translator.when(() -> Translator.get(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        translator.close();
    }

    @ParameterizedTest(name = "[{index}] {0} {1} + {2} -> {3}")
    @MethodSource("transitionCases")
    void transitionFollowsStateTable(DeliveryProjectStatus projectStatus, DeliveryMilestoneStatus from,
            DeliveryMilestoneCommand command, DeliveryMilestoneStatus expected, String expectedErrorKey) {
        if (expectedErrorKey == null) {
            assertSame(expected, DeliveryWorkflowRules.transition(projectStatus, from, command));
        } else {
            assertConflict(() -> DeliveryWorkflowRules.transition(projectStatus, from, command), expectedErrorKey);
        }
    }

    static Stream<Arguments> transitionCases() {
        return Stream.of(
                // 合法迁移：OPEN/CHANGES_REQUESTED 提交，IN_REVIEW 退回或通过
                Arguments.of(ACTIVE, OPEN, DeliveryMilestoneCommand.SUBMIT, IN_REVIEW, null),
                Arguments.of(ACTIVE, CHANGES_REQUESTED, DeliveryMilestoneCommand.SUBMIT, IN_REVIEW, null),
                Arguments.of(ACTIVE, IN_REVIEW, DeliveryMilestoneCommand.REJECT, CHANGES_REQUESTED, null),
                Arguments.of(ACTIVE, IN_REVIEW, DeliveryMilestoneCommand.APPROVE, ACCEPTED, null),
                // 状态不符：待审态重复提交、未提交就验收、已退回/未提交时通过
                Arguments.of(ACTIVE, IN_REVIEW, DeliveryMilestoneCommand.SUBMIT, null,
                        "delivery.conflict.revision_changed"),
                Arguments.of(ACTIVE, OPEN, DeliveryMilestoneCommand.REJECT, null,
                        "delivery.conflict.revision_changed"),
                Arguments.of(ACTIVE, OPEN, DeliveryMilestoneCommand.APPROVE, null,
                        "delivery.conflict.revision_changed"),
                Arguments.of(ACTIVE, CHANGES_REQUESTED, DeliveryMilestoneCommand.REJECT, null,
                        "delivery.conflict.revision_changed"),
                Arguments.of(ACTIVE, CHANGES_REQUESTED, DeliveryMilestoneCommand.APPROVE, null,
                        "delivery.conflict.revision_changed"),
                // 已通过里程碑只读：任何命令都返回里程碑已完成
                Arguments.of(ACTIVE, ACCEPTED, DeliveryMilestoneCommand.SUBMIT, null,
                        "delivery.conflict.milestone_closed"),
                Arguments.of(ACTIVE, ACCEPTED, DeliveryMilestoneCommand.REJECT, null,
                        "delivery.conflict.milestone_closed"),
                Arguments.of(ACTIVE, ACCEPTED, DeliveryMilestoneCommand.APPROVE, null,
                        "delivery.conflict.milestone_closed"),
                // 项目已归档优先于里程碑状态：任何命令一律项目已归档
                Arguments.of(ARCHIVED, OPEN, DeliveryMilestoneCommand.SUBMIT, null,
                        "delivery.conflict.project_closed"),
                Arguments.of(ARCHIVED, CHANGES_REQUESTED, DeliveryMilestoneCommand.SUBMIT, null,
                        "delivery.conflict.project_closed"),
                Arguments.of(ARCHIVED, IN_REVIEW, DeliveryMilestoneCommand.APPROVE, null,
                        "delivery.conflict.project_closed"),
                Arguments.of(ARCHIVED, IN_REVIEW, DeliveryMilestoneCommand.REJECT, null,
                        "delivery.conflict.project_closed"),
                Arguments.of(ARCHIVED, ACCEPTED, DeliveryMilestoneCommand.APPROVE, null,
                        "delivery.conflict.project_closed"));
    }

    @Test
    void transitionRejectsNullStatusOrCommand() {
        assertThrows(IllegalArgumentException.class,
                () -> DeliveryWorkflowRules.transition(ACTIVE, null, DeliveryMilestoneCommand.SUBMIT));
        assertThrows(IllegalArgumentException.class,
                () -> DeliveryWorkflowRules.transition(ACTIVE, OPEN, null));
    }

    @ParameterizedTest(name = "[{index}] actual={0}, expected={1}, accepted={2}")
    @CsvSource({"0,0,true", "3,3,true", "0,1,false", "1,0,false", "2,3,false"})
    void requireExpectedVersionRejectsStalePageWithConflict(int currentLockVersion, int expectedVersion,
            boolean accepted) {
        if (accepted) {
            DeliveryWorkflowRules.requireExpectedVersion(currentLockVersion, expectedVersion);
        } else {
            assertConflict(() -> DeliveryWorkflowRules.requireExpectedVersion(currentLockVersion, expectedVersion),
                    "delivery.conflict.version_stale");
        }
    }

    @ParameterizedTest(name = "[{index}] rev={0}, criteria={1}, frozen={2} -> {3}")
    @MethodSource("criteriaSnapshotCases")
    void criteriaSnapshotFreezesOnFirstSubmitAndIgnoresLaterCriteria(int milestoneRevisionNo,
            String milestoneCriteria, String frozenSnapshot, String expectedSnapshot) {
        assertEquals(expectedSnapshot, DeliveryWorkflowRules.resolveCriteriaSnapshot(milestoneRevisionNo,
                milestoneCriteria, frozenSnapshot));
    }

    static Stream<Arguments> criteriaSnapshotCases() {
        return Stream.of(
                // 首次提交：取里程碑当前标准（去首尾空白）作为冻结值
                Arguments.of(0, "日期与报名页一致、二维码可读", null, "日期与报名页一致、二维码可读"),
                Arguments.of(0, "  日期与报名页一致  ", null, "日期与报名页一致"),
                // 后续版本：沿用首次冻结值，即使里程碑标准被改动或为空也不受影响
                Arguments.of(1, "日期与报名页一致", "日期与报名页一致", "日期与报名页一致"),
                Arguments.of(2, "被改动的标准", "日期与报名页一致", "日期与报名页一致"),
                Arguments.of(3, null, "日期与报名页一致", "日期与报名页一致"));
    }

    @ParameterizedTest(name = "[{index}] rev={0}, criteria={1}")
    @MethodSource("blankCriteriaCases")
    void criteriaSnapshotRejectsBlankCriteriaOnFirstSubmit(int milestoneRevisionNo, String milestoneCriteria) {
        assertError(() -> DeliveryWorkflowRules.resolveCriteriaSnapshot(milestoneRevisionNo, milestoneCriteria,
                null), CrmHttpResultCode.VALIDATE_FAILED, "delivery.param.criteria_required");
    }

    static Stream<Arguments> blankCriteriaCases() {
        return Stream.of(Arguments.of(0, "   "), Arguments.of(0, ""));
    }

    @ParameterizedTest(name = "[{index}] rev={0}, frozen={1}")
    @MethodSource("missingFrozenSnapshotCases")
    void criteriaSnapshotRejectsMissingFrozenSnapshotOnLaterRevisions(int milestoneRevisionNo,
            String frozenSnapshot) {
        assertThrows(IllegalStateException.class,
                () -> DeliveryWorkflowRules.resolveCriteriaSnapshot(milestoneRevisionNo, "标准", frozenSnapshot));
    }

    static Stream<Arguments> missingFrozenSnapshotCases() {
        return Stream.of(Arguments.of(1, (String) null), Arguments.of(2, ""), Arguments.of(3, "   "));
    }

    @ParameterizedTest(name = "[{index}] rev={0} -> {1}")
    @CsvSource({"0,1", "1,2", "2,3", "9,10"})
    void nextRevisionNoIncrements(int currentRevisionNo, int expectedRevisionNo) {
        assertEquals(expectedRevisionNo, DeliveryWorkflowRules.nextRevisionNo(currentRevisionNo));
    }

    @Test
    void nextRevisionNoRejectsNegativeRevision() {
        assertThrows(IllegalStateException.class, () -> DeliveryWorkflowRules.nextRevisionNo(-1));
    }

    @ParameterizedTest(name = "[{index}] {0} {1} rev={2} -> {3}")
    @MethodSource("milestoneEditableCases")
    void milestoneIsEditableOnlyBeforeFirstSubmit(DeliveryProjectStatus projectStatus,
            DeliveryMilestoneStatus milestoneStatus, int revisionNo, String expectedErrorKey) {
        if (expectedErrorKey == null) {
            DeliveryWorkflowRules.requireMilestoneEditable(projectStatus, milestoneStatus, revisionNo);
        } else {
            assertConflict(() -> DeliveryWorkflowRules.requireMilestoneEditable(projectStatus, milestoneStatus,
                    revisionNo), expectedErrorKey);
        }
    }

    static Stream<Arguments> milestoneEditableCases() {
        return Stream.of(
                Arguments.of(ACTIVE, OPEN, 0, null),
                // 首次提交后标准冻结：任何非 OPEN 或已生成版本的编辑均拒绝
                Arguments.of(ACTIVE, OPEN, 1, "delivery.conflict.revision_changed"),
                Arguments.of(ACTIVE, IN_REVIEW, 1, "delivery.conflict.revision_changed"),
                Arguments.of(ACTIVE, CHANGES_REQUESTED, 1, "delivery.conflict.revision_changed"),
                Arguments.of(ACTIVE, ACCEPTED, 1, "delivery.conflict.milestone_closed"),
                Arguments.of(ARCHIVED, OPEN, 0, "delivery.conflict.project_closed"),
                Arguments.of(ARCHIVED, ACCEPTED, 1, "delivery.conflict.project_closed"));
    }

    @ParameterizedTest(name = "[{index}] {0} {1} -> {2}")
    @MethodSource("archivableCases")
    void archiveRequiresAtLeastOneMilestoneAndAllAccepted(DeliveryProjectStatus projectStatus,
            List<DeliveryMilestoneStatus> milestoneStatuses, String expectedErrorKey) {
        if (expectedErrorKey == null) {
            DeliveryWorkflowRules.requireArchivable(projectStatus, milestoneStatuses);
        } else {
            assertConflict(() -> DeliveryWorkflowRules.requireArchivable(projectStatus, milestoneStatuses),
                    expectedErrorKey);
        }
    }

    static Stream<Arguments> archivableCases() {
        return Stream.of(
                Arguments.of(ACTIVE, List.of(ACCEPTED), null),
                Arguments.of(ACTIVE, List.of(ACCEPTED, ACCEPTED), null),
                Arguments.of(ACTIVE, List.of(), "delivery.conflict.milestones_pending"),
                Arguments.of(ACTIVE, (List<DeliveryMilestoneStatus>) null, "delivery.conflict.milestones_pending"),
                Arguments.of(ACTIVE, List.of(ACCEPTED, OPEN), "delivery.conflict.milestones_pending"),
                Arguments.of(ACTIVE, List.of(ACCEPTED, IN_REVIEW), "delivery.conflict.milestones_pending"),
                Arguments.of(ACTIVE, List.of(ACCEPTED, CHANGES_REQUESTED),
                        "delivery.conflict.milestones_pending"),
                Arguments.of(ARCHIVED, List.of(ACCEPTED), "delivery.conflict.project_closed"),
                Arguments.of(ARCHIVED, List.of(), "delivery.conflict.project_closed"));
    }

    @Test
    void selfReviewIsForbiddenWithDedicatedMessage() {
        assertError(() -> DeliveryWorkflowRules.requireNotSelfReview("u-1", "u-1"),
                CrmHttpResultCode.FORBIDDEN, "delivery.self_review.forbidden");
        DeliveryWorkflowRules.requireNotSelfReview("u-2", "u-1");
        DeliveryWorkflowRules.requireNotSelfReview(null, "u-1");
    }

    private void assertConflict(Executable executable, String messageKey) {
        assertError(executable, CrmHttpResultCode.CONFLICT, messageKey);
    }

    private void assertError(Executable executable, CrmHttpResultCode code, String messageKey) {
        GenericException exception = assertThrows(GenericException.class, executable);
        assertSame(code, exception.getErrorCode());
        assertEquals(messageKey, exception.getMessage());
    }
}

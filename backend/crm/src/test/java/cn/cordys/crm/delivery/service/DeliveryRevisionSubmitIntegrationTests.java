package cn.cordys.crm.delivery.service;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModel;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CodingUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.delivery.constants.DeliveryEventAction;
import cn.cordys.crm.delivery.constants.DeliveryMemberRole;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.domain.DeliveryEvent;
import cn.cordys.crm.delivery.domain.DeliveryMember;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.domain.DeliveryReceipt;
import cn.cordys.crm.delivery.domain.DeliveryRevision;
import cn.cordys.crm.delivery.domain.DeliveryRevisionFile;
import cn.cordys.crm.delivery.dto.request.DeliveryRevisionSubmitRequest;
import cn.cordys.crm.delivery.dto.response.DeliveryRevisionSubmitResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryMilestoneAddResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectAddResponse;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.domain.Role;
import cn.cordys.crm.system.domain.RolePermission;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.domain.UserRole;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import jakarta.annotation.Resource;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * W04.2 提交命令的服务层集成测试（真实 MySQL 容器 + 完整应用上下文 + 附件绑定测试夹具）。
 * <p>
 * 附件正式绑定在 W04.3 接入，本测试通过 {@link FixtureRevisionFileBinder} 写 {@code delivery_revision_file}，
 * 不经过 HTTP 入口（W04.2 不开放无附件提交入口）。覆盖：首次提交落库字段与锁序结果、同键同载荷回放、
 * 同键异载荷 409/101409、回执存在后撤权不回放、重交生成 V2 并沿用冻结标准、文件绑定失败整体回滚及
 * 同请求重试成功、缺可用验收人/过期版本无写入、同键并发提交只产生一条版本/事件/回执。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(DeliveryRevisionSubmitIntegrationTests.FixtureConfig.class)
@Tag("integration")
class DeliveryRevisionSubmitIntegrationTests extends BaseTest {

    private static final String PROJECT_ADD = "/delivery/project/add";
    private static final String MEMBERS = "/delivery/project/members";
    private static final String MILESTONE_ADD = "/delivery/milestone/add";

    @Resource
    private DeliveryRevisionService deliveryRevisionService;
    @Resource
    private FixtureRevisionFileBinder fixtureBinder;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<DeliveryProject> projectMapper;
    @Resource
    private BaseMapper<DeliveryMember> memberMapper;
    @Resource
    private BaseMapper<DeliveryMilestone> milestoneMapper;
    @Resource
    private BaseMapper<DeliveryRevision> revisionMapper;
    @Resource
    private BaseMapper<DeliveryRevisionFile> revisionFileMapper;
    @Resource
    private BaseMapper<DeliveryEvent> eventMapper;
    @Resource
    private BaseMapper<DeliveryReceipt> receiptMapper;
    @Resource
    private BaseMapper<User> userMapper;
    @Resource
    private BaseMapper<Role> roleMapper;
    @Resource
    private BaseMapper<RolePermission> rolePermissionMapper;
    @Resource
    private BaseMapper<UserRole> userRoleMapper;
    @Resource
    private BaseMapper<OrganizationUser> organizationUserMapper;

    private final List<String> customerIds = new ArrayList<>();
    private final List<String> projectIds = new ArrayList<>();
    private final List<String> milestoneIds = new ArrayList<>();
    private final List<String> userIds = new ArrayList<>();
    private final Map<String, String> roleIdByUserId = new LinkedHashMap<>();
    private final Set<String> grantedPermissions = new LinkedHashSet<>();

    @BeforeEach
    void resetFixtureBinder() {
        fixtureBinder.failAfterPersist = false;
    }

    @AfterEach
    void cleanUpTestData() {
        fixtureBinder.failAfterPersist = false;
        Set<String> allMilestoneIds = new LinkedHashSet<>(milestoneIds);
        for (String projectId : projectIds) {
            DeliveryMilestone milestoneExample = new DeliveryMilestone();
            milestoneExample.setProjectId(projectId);
            List<DeliveryMilestone> projectMilestones = milestoneMapper.select(milestoneExample);
            if (projectMilestones != null) {
                projectMilestones.forEach(milestone -> allMilestoneIds.add(milestone.getId()));
            }
        }
        for (String milestoneId : allMilestoneIds) {
            DeliveryRevision revisionExample = new DeliveryRevision();
            revisionExample.setMilestoneId(milestoneId);
            List<DeliveryRevision> revisions = revisionMapper.select(revisionExample);
            if (revisions != null) {
                for (DeliveryRevision revision : revisions) {
                    DeliveryRevisionFile fileExample = new DeliveryRevisionFile();
                    fileExample.setRevisionId(revision.getId());
                    revisionFileMapper.delete(fileExample);
                }
            }
            revisionMapper.delete(revisionExample);
        }
        for (String projectId : projectIds) {
            DeliveryEvent eventExample = new DeliveryEvent();
            eventExample.setProjectId(projectId);
            eventMapper.delete(eventExample);
            DeliveryMember memberExample = new DeliveryMember();
            memberExample.setProjectId(projectId);
            memberMapper.delete(memberExample);
            DeliveryMilestone milestoneExample = new DeliveryMilestone();
            milestoneExample.setProjectId(projectId);
            milestoneMapper.delete(milestoneExample);
            projectMapper.deleteByPrimaryKey(projectId);
        }
        for (String userId : userIds) {
            DeliveryReceipt receiptExample = new DeliveryReceipt();
            receiptExample.setActorId(userId);
            receiptMapper.delete(receiptExample);
            String roleId = roleIdByUserId.get(userId);
            if (roleId != null) {
                RolePermission rolePermissionExample = new RolePermission();
                rolePermissionExample.setRoleId(roleId);
                rolePermissionMapper.delete(rolePermissionExample);
                roleMapper.deleteByPrimaryKey(roleId);
            }
            UserRole userRoleExample = new UserRole();
            userRoleExample.setUserId(userId);
            userRoleMapper.delete(userRoleExample);
            OrganizationUser organizationUserExample = new OrganizationUser();
            organizationUserExample.setUserId(userId);
            organizationUserMapper.delete(organizationUserExample);
            userMapper.deleteByPrimaryKey(userId);
            permissionCache.clearCache(userId, DEFAULT_ORGANIZATION_ID);
        }
        projectIds.clear();
        milestoneIds.clear();
        customerIds.forEach(customerMapper::deleteByPrimaryKey);
        customerIds.clear();
        userIds.clear();
        roleIdByUserId.clear();
        grantedPermissions.clear();
    }

    @Test
    void firstSubmitPersistsRevisionFilesEventAndReceiptThenReplaysSameRequest() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "  日期与报名页一致、二维码可读  ");
        int baseEventCount = eventsOf(project.getId()).size();
        String temp1 = "tmp" + IDGenerator.nextStr();
        String temp2 = "tmp" + IDGenerator.nextStr();
        String requestId = "req-" + IDGenerator.nextStr();
        DeliveryRevisionSubmitRequest request = submitRequest(milestoneId, 0, "  首次提交说明  ",
                List.of(temp1, temp2), requestId);

        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(), request);

        assertNotNull(response.getRevisionId());
        assertEquals(milestoneId, response.getMilestoneId());
        assertEquals(1, response.getRevisionNo());
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), response.getStatus());
        assertEquals(1, response.getLockVersion());
        assertFalse(response.getReplayed());
        assertNotNull(response.getSubmittedAt());
        assertEquals(2, response.getFiles().size());
        assertEquals("fixture-" + temp1 + ".pdf", response.getFiles().get(0).getFileName());
        assertEquals(1024L, response.getFiles().get(0).getSize());
        assertEquals(DeliveryPayloadHasher.sha256Hex(temp1), response.getFiles().get(0).getSha256());
        assertEquals("fixture-" + temp2 + ".pdf", response.getFiles().get(1).getFileName());
        assertEquals(1025L, response.getFiles().get(1).getSize());
        assertEquals(DeliveryPayloadHasher.sha256Hex(temp2), response.getFiles().get(1).getSha256());
        assertNotNull(response.getFiles().get(0).getAttachmentId());
        assertNotEquals(response.getFiles().get(0).getAttachmentId(), response.getFiles().get(1).getAttachmentId());

        long submittedAt = response.getSubmittedAt();
        DeliveryMilestone milestone = milestoneMapper.selectByPrimaryKey(milestoneId);
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), milestone.getStatus());
        assertEquals(response.getRevisionId(), milestone.getCurrentRevisionId());
        assertNull(milestone.getAcceptedRevisionId());
        assertEquals(1, milestone.getRevisionNo());
        assertEquals(1, milestone.getLockVersion());
        assertEquals(deliverer.userId(), milestone.getUpdateUser());

        List<DeliveryRevision> revisions = revisionsOf(milestoneId);
        assertEquals(1, revisions.size());
        DeliveryRevision revision = revisions.get(0);
        assertEquals(response.getRevisionId(), revision.getId());
        assertEquals(1, revision.getRevisionNo());
        assertEquals("首次提交说明", revision.getSummary());
        assertEquals("日期与报名页一致、二维码可读", revision.getCriteriaSnapshot());
        assertEquals(deliverer.userId(), revision.getSubmittedBy());
        assertEquals(submittedAt, revision.getSubmittedAt());
        assertEquals(DEFAULT_ORGANIZATION_ID, revision.getOrganizationId());
        assertEquals(deliverer.userId(), revision.getCreateUser());
        assertEquals(deliverer.userId(), revision.getUpdateUser());
        assertEquals(submittedAt, revision.getCreateTime());
        assertEquals(submittedAt, revision.getUpdateTime());

        List<DeliveryRevisionFile> files = revisionFilesOf(response.getRevisionId());
        assertEquals(2, files.size());
        assertEquals(Set.of(temp1, temp2),
                files.stream().map(DeliveryRevisionFile::getSourceTempId).collect(Collectors.toSet()));
        assertEquals(Set.of(response.getFiles().get(0).getAttachmentId(), response.getFiles().get(1).getAttachmentId()),
                files.stream().map(DeliveryRevisionFile::getAttachmentId).collect(Collectors.toSet()));
        files.forEach(file -> {
            assertEquals(DEFAULT_ORGANIZATION_ID, file.getOrganizationId());
            assertEquals(deliverer.userId(), file.getCreateUser());
            assertEquals(response.getRevisionId(), file.getRevisionId());
        });

        List<DeliveryEvent> events = eventsOf(project.getId());
        List<DeliveryEvent> submittedEvents = events.stream()
                .filter(event -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(event.getAction()))
                .toList();
        assertEquals(1, submittedEvents.size());
        DeliveryEvent submittedEvent = submittedEvents.get(0);
        assertEquals(project.getId(), submittedEvent.getProjectId());
        assertEquals(milestoneId, submittedEvent.getMilestoneId());
        assertEquals(response.getRevisionId(), submittedEvent.getRevisionId());
        assertEquals(deliverer.userId(), submittedEvent.getActorId());
        assertEquals(DeliveryMilestoneStatus.OPEN.name(), submittedEvent.getBeforeState());
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), submittedEvent.getAfterState());
        assertEquals(requestId, submittedEvent.getRequestId());
        assertEquals(submittedAt, submittedEvent.getCreateTime());
        assertEquals(baseEventCount + 1, events.size());

        List<DeliveryReceipt> receipts = receiptsOf(deliverer.userId());
        assertEquals(1, receipts.size());
        DeliveryReceipt receipt = receipts.get(0);
        assertEquals("SUBMIT_REVISION", receipt.getCommand());
        assertEquals(requestId, receipt.getRequestId());
        assertEquals(DeliveryPayloadHasher.submitHash(project.getId(), milestoneId, 0, "首次提交说明",
                List.of(temp1, temp2)), receipt.getPayloadHash());
        assertEquals(response.getRevisionId(), receipt.getResultRef());
        assertEquals(DEFAULT_ORGANIZATION_ID, receipt.getOrganizationId());
        assertEquals(deliverer.userId(), receipt.getActorId());
        assertEquals(submittedAt, receipt.getCreateTime());

        // 同键同载荷重放：只返回原版本引用，不新增版本/文件/事件/回执
        DeliveryRevisionSubmitResponse replay = submitAs(deliverer.userId(), request);
        assertEquals(Boolean.TRUE, replay.getReplayed());
        assertEquals(response.getRevisionId(), replay.getRevisionId());
        assertEquals(milestoneId, replay.getMilestoneId());
        assertEquals(1, replay.getRevisionNo());
        assertEquals(submittedAt, replay.getSubmittedAt());
        assertNull(replay.getStatus());
        assertNull(replay.getLockVersion());
        assertNull(replay.getFiles());
        assertEquals(1, revisionsOf(milestoneId).size());
        assertEquals(2, revisionFilesOf(response.getRevisionId()).size());
        assertEquals(baseEventCount + 1, eventsOf(project.getId()).size());
        assertEquals(1, receiptsOf(deliverer.userId()).size());
        assertEquals(1, milestoneMapper.selectByPrimaryKey(milestoneId).getLockVersion());

        // 同键异载：改提交说明 → 409/101409，不产生新记录
        DeliveryRevisionSubmitRequest changed = submitRequest(milestoneId, 0, "修改后的说明",
                List.of(temp1, temp2), requestId);
        GenericException reused = assertThrows(GenericException.class,
                () -> submitAs(deliverer.userId(), changed));
        assertSame(CrmHttpResultCode.REQUEST_CONFLICT, reused.getErrorCode());
        assertEquals(101409, reused.getErrorCode().getCode());
        assertEquals("请求号已用于其他内容，请刷新后重试", reused.getMessage());
        assertEquals(1, revisionsOf(milestoneId).size());
        assertEquals(baseEventCount + 1, eventsOf(project.getId()).size());
        assertEquals(1, receiptsOf(deliverer.userId()).size());

        // 新请求号但过期状态/锁版本：里程碑已 IN_REVIEW → 409，不产生新记录
        DeliveryRevisionSubmitRequest stale = submitRequest(milestoneId, 0, "重复提交说明",
                List.of("tmp" + IDGenerator.nextStr()), "req-" + IDGenerator.nextStr());
        GenericException conflict = assertThrows(GenericException.class,
                () -> submitAs(deliverer.userId(), stale));
        assertSame(CrmHttpResultCode.CONFLICT, conflict.getErrorCode());
        assertEquals("版本已更新，请刷新后查看最新版本", conflict.getMessage());
        assertEquals(1, revisionsOf(milestoneId).size());
        assertEquals(baseEventCount + 1, eventsOf(project.getId()).size());
        assertEquals(1, receiptsOf(deliverer.userId()).size());
    }

    @Test
    void replayRequiresCurrentPermissionAfterMemberRemoved() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");
        String tempId = "tmp" + IDGenerator.nextStr();
        String requestId = "req-" + IDGenerator.nextStr();
        DeliveryRevisionSubmitRequest request = submitRequest(milestoneId, 0, "首次提交说明",
                List.of(tempId), requestId);
        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(), request);
        assertEquals(Boolean.FALSE, response.getReplayed());

        // 负责人移除提交人（保留验收人，满足待审时保留验收人规则；项目锁版本在首次保存成员后为 1）
        saveMembers(project.getId(), 1, List.of(member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));

        GenericException forbidden = assertThrows(GenericException.class,
                () -> submitAs(deliverer.userId(), request));
        assertSame(CrmHttpResultCode.FORBIDDEN, forbidden.getErrorCode());
        assertEquals("资源不存在或无权访问", forbidden.getMessage());
        assertEquals(1, revisionsOf(milestoneId).size());
        assertEquals(1, revisionFilesOf(response.getRevisionId()).size());
        assertEquals(1, receiptsOf(deliverer.userId()).size());
    }

    @Test
    void submitEnforcesDelivererRoleAndProjectVisibility() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        TestUser outsider = createUser("交付-非成员丁", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");

        // 负责人（管理员）不是交付成员：403 动作不允许
        GenericException ownerSubmit = assertThrows(GenericException.class,
                () -> submitAs(InternalUser.ADMIN.getValue(),
                        submitRequest(milestoneId, 0, "负责人提交", List.of("tmp" + IDGenerator.nextStr()),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.FORBIDDEN, ownerSubmit.getErrorCode());
        assertEquals("当前操作不允许", ownerSubmit.getMessage());

        // 验收人尝试提交：403 动作不允许
        GenericException reviewerSubmit = assertThrows(GenericException.class,
                () -> submitAs(reviewer.userId(),
                        submitRequest(milestoneId, 0, "验收人提交", List.of("tmp" + IDGenerator.nextStr()),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.FORBIDDEN, reviewerSubmit.getErrorCode());
        assertEquals("当前操作不允许", reviewerSubmit.getMessage());

        // 非成员尝试提交：403 通用不可见文案（不泄漏项目/里程碑）
        GenericException outsiderSubmit = assertThrows(GenericException.class,
                () -> submitAs(outsider.userId(),
                        submitRequest(milestoneId, 0, "非成员提交", List.of("tmp" + IDGenerator.nextStr()),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.FORBIDDEN, outsiderSubmit.getErrorCode());
        assertEquals("资源不存在或无权访问", outsiderSubmit.getMessage());

        DeliveryMilestone milestone = milestoneMapper.selectByPrimaryKey(milestoneId);
        assertEquals(DeliveryMilestoneStatus.OPEN.name(), milestone.getStatus());
        assertEquals(0, milestone.getLockVersion());
        assertTrue(revisionsOf(milestoneId).isEmpty());
        assertEquals(0, eventsOf(project.getId()).stream()
                .filter(event -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(event.getAction()))
                .count());
    }

    @Test
    void resubmitAfterFixtureChangeRequestGeneratesV2WithFrozenCriteria() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-重交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));

        // 夹具基线：V1 已生成并被退回（CHANGES_REQUESTED，锁 2，当前版本指向 V1），退回命令在 W05.1 落地
        long baseTime = System.currentTimeMillis() - 60_000;
        String v1Id = IDGenerator.nextStr();
        DeliveryMilestone milestone = fixtureMilestone(project.getId(), "招新海报 V1", "被改动的标准",
                DeliveryMilestoneStatus.CHANGES_REQUESTED, v1Id, 1, 2);
        DeliveryRevision v1 = new DeliveryRevision();
        v1.setId(v1Id);
        v1.setMilestoneId(milestone.getId());
        v1.setRevisionNo(1);
        v1.setSummary("V1 提交说明");
        v1.setCriteriaSnapshot("首次冻结标准");
        v1.setSubmittedBy(deliverer.userId());
        v1.setSubmittedAt(baseTime);
        v1.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        applyAudit(v1, deliverer.userId(), baseTime);
        revisionMapper.insert(v1);
        DeliveryRevisionFile v1File = new DeliveryRevisionFile();
        v1File.setId(IDGenerator.nextStr());
        v1File.setRevisionId(v1Id);
        v1File.setAttachmentId(IDGenerator.nextStr());
        v1File.setSourceTempId("tmpv1" + IDGenerator.nextStr());
        v1File.setFileName("V1-招新海报.pdf");
        v1File.setSize(2048L);
        v1File.setSha256("d".repeat(64));
        v1File.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        applyAudit(v1File, deliverer.userId(), baseTime);
        revisionFileMapper.insert(v1File);

        String tempId = "tmp" + IDGenerator.nextStr();
        String requestId = "req-" + IDGenerator.nextStr();
        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(),
                submitRequest(milestone.getId(), 2, "  修订后再次提交  ", List.of(tempId), requestId));

        assertNotNull(response.getRevisionId());
        assertNotEquals(v1Id, response.getRevisionId());
        assertEquals(2, response.getRevisionNo());
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), response.getStatus());
        assertEquals(3, response.getLockVersion());
        assertEquals(Boolean.FALSE, response.getReplayed());

        DeliveryMilestone reloaded = milestoneMapper.selectByPrimaryKey(milestone.getId());
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), reloaded.getStatus());
        assertEquals(response.getRevisionId(), reloaded.getCurrentRevisionId());
        assertNull(reloaded.getAcceptedRevisionId());
        assertEquals(2, reloaded.getRevisionNo());
        assertEquals(3, reloaded.getLockVersion());

        List<DeliveryRevision> revisions = revisionsOf(milestone.getId()).stream()
                .sorted((a, b) -> Integer.compare(a.getRevisionNo(), b.getRevisionNo()))
                .toList();
        assertEquals(2, revisions.size());
        DeliveryRevision v1Reloaded = revisions.get(0);
        assertEquals(v1Id, v1Reloaded.getId());
        assertEquals("V1 提交说明", v1Reloaded.getSummary());
        assertEquals("首次冻结标准", v1Reloaded.getCriteriaSnapshot());
        assertEquals(baseTime, v1Reloaded.getSubmittedAt());
        DeliveryRevision v2 = revisions.get(1);
        assertEquals(response.getRevisionId(), v2.getId());
        assertEquals(2, v2.getRevisionNo());
        assertEquals("修订后再次提交", v2.getSummary());
        // V2 沿用 V1 首次冻结的验收标准，忽略里程碑上被改动的标准
        assertEquals("首次冻结标准", v2.getCriteriaSnapshot());
        assertEquals(deliverer.userId(), v2.getSubmittedBy());

        List<DeliveryRevisionFile> v1Files = revisionFilesOf(v1Id);
        assertEquals(1, v1Files.size());
        assertEquals(v1File.getAttachmentId(), v1Files.get(0).getAttachmentId());
        assertEquals("V1-招新海报.pdf", v1Files.get(0).getFileName());
        assertEquals(1, revisionFilesOf(response.getRevisionId()).size());
        assertEquals(tempId, revisionFilesOf(response.getRevisionId()).get(0).getSourceTempId());

        DeliveryEvent event = eventsOf(project.getId()).stream()
                .filter(item -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(item.getAction()))
                .findFirst().orElseThrow();
        assertEquals(DeliveryMilestoneStatus.CHANGES_REQUESTED.name(), event.getBeforeState());
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), event.getAfterState());
        assertEquals(response.getRevisionId(), event.getRevisionId());
        assertEquals(requestId, event.getRequestId());

        List<DeliveryReceipt> receipts = receiptsOf(deliverer.userId());
        assertEquals(1, receipts.size());
        assertEquals(response.getRevisionId(), receipts.get(0).getResultRef());
        assertEquals(requestId, receipts.get(0).getRequestId());
    }

    @Test
    void failedFileBindingRollsBackAllWritesAndSameRequestRetrySucceeds() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-回滚人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");
        int baseEventCount = eventsOf(project.getId()).size();
        String temp1 = "tmp" + IDGenerator.nextStr();
        String temp2 = "tmp" + IDGenerator.nextStr();
        String requestId = "req-" + IDGenerator.nextStr();
        DeliveryRevisionSubmitRequest request = submitRequest(milestoneId, 0, "回滚验证提交",
                List.of(temp1, temp2), requestId);

        fixtureBinder.failAfterPersist = true;
        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> submitAs(deliverer.userId(), request));
        assertTrue(hasCauseMessage(failure, "fixture revision file binding failure"));

        // 文件绑定在写入版本与版本附件之后失败：里程碑条件更新、版本、版本附件、事件、回执必须全部回滚
        DeliveryMilestone milestone = milestoneMapper.selectByPrimaryKey(milestoneId);
        assertEquals(DeliveryMilestoneStatus.OPEN.name(), milestone.getStatus());
        assertNull(milestone.getCurrentRevisionId());
        assertNull(milestone.getAcceptedRevisionId());
        assertEquals(0, milestone.getRevisionNo());
        assertEquals(0, milestone.getLockVersion());
        assertTrue(revisionsOf(milestoneId).isEmpty());
        assertEquals(0, eventsOf(project.getId()).stream()
                .filter(event -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(event.getAction()))
                .count());
        assertEquals(baseEventCount, eventsOf(project.getId()).size());
        assertTrue(receiptsOf(deliverer.userId()).isEmpty());

        // 失败未留下任何半成品：按原请求重试应正常成功并生成 V1
        fixtureBinder.failAfterPersist = false;
        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(), request);
        assertEquals(Boolean.FALSE, response.getReplayed());
        assertEquals(1, response.getRevisionNo());
        assertEquals(1, response.getLockVersion());
        assertEquals(Set.of(temp1, temp2), revisionFilesOf(response.getRevisionId()).stream()
                .map(DeliveryRevisionFile::getSourceTempId).collect(Collectors.toSet()));
        assertEquals(1, revisionsOf(milestoneId).size());
        assertEquals(1, receiptsOf(deliverer.userId()).size());
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(),
                milestoneMapper.selectByPrimaryKey(milestoneId).getStatus());
        assertEquals(1, milestoneMapper.selectByPrimaryKey(milestoneId).getLockVersion());
    }

    @Test
    void submitRequiresAvailableReviewerAndMatchingExpectedVersion() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");

        GenericException noReviewer = assertThrows(GenericException.class,
                () -> submitAs(deliverer.userId(),
                        submitRequest(milestoneId, 0, "无验收人提交", List.of("tmp" + IDGenerator.nextStr()),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.CONFLICT, noReviewer.getErrorCode());
        assertEquals("没有可用的验收人，请先由负责人配置验收人", noReviewer.getMessage());
        assertEquals(DeliveryMilestoneStatus.OPEN.name(),
                milestoneMapper.selectByPrimaryKey(milestoneId).getStatus());
        assertTrue(revisionsOf(milestoneId).isEmpty());

        saveMembers(project.getId(), 1, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        GenericException stale = assertThrows(GenericException.class,
                () -> submitAs(deliverer.userId(),
                        submitRequest(milestoneId, 5, "过期版本提交", List.of("tmp" + IDGenerator.nextStr()),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.CONFLICT, stale.getErrorCode());
        assertEquals("页面数据已过期，请刷新后重试", stale.getMessage());
        assertEquals(0, milestoneMapper.selectByPrimaryKey(milestoneId).getLockVersion());
        assertTrue(revisionsOf(milestoneId).isEmpty());
        assertTrue(receiptsOf(deliverer.userId()).isEmpty());
        assertEquals(0, eventsOf(project.getId()).stream()
                .filter(event -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(event.getAction()))
                .count());

        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(),
                submitRequest(milestoneId, 0, "补齐验收人后提交", List.of("tmp" + IDGenerator.nextStr()),
                        "req-" + IDGenerator.nextStr()));
        assertEquals(Boolean.FALSE, response.getReplayed());
        assertEquals(1, response.getRevisionNo());
        assertEquals(1, response.getLockVersion());
        assertEquals(1, revisionsOf(milestoneId).size());
    }

    @Test
    void concurrentSameRequestSubmitsProduceSingleRevisionAndOneReplay() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-并发提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");
        String tempId = "tmp" + IDGenerator.nextStr();
        String requestId = "req-" + IDGenerator.nextStr();
        DeliveryRevisionSubmitRequest request = submitRequest(milestoneId, 0, "并发同键提交",
                List.of(tempId), requestId);

        int threads = 2;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<DeliveryRevisionSubmitResponse>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(10, TimeUnit.SECONDS));
                    return submitAs(deliverer.userId(), request);
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<DeliveryRevisionSubmitResponse> responses = new ArrayList<>();
            for (Future<DeliveryRevisionSubmitResponse> future : futures) {
                responses.add(future.get(30, TimeUnit.SECONDS));
            }

            assertEquals(2, responses.size());
            long freshCount = responses.stream().filter(item -> Boolean.FALSE.equals(item.getReplayed())).count();
            long replayCount = responses.stream().filter(item -> Boolean.TRUE.equals(item.getReplayed())).count();
            assertEquals(1, freshCount);
            assertEquals(1, replayCount);
            assertEquals(responses.get(0).getRevisionId(), responses.get(1).getRevisionId());
            assertEquals(1, responses.get(0).getRevisionNo());
        } finally {
            executor.shutdownNow();
        }

        DeliveryMilestone milestone = milestoneMapper.selectByPrimaryKey(milestoneId);
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), milestone.getStatus());
        assertEquals(1, milestone.getLockVersion());
        assertEquals(1, milestone.getRevisionNo());
        assertEquals(1, revisionsOf(milestoneId).size());
        assertEquals(1, revisionFilesOf(milestone.getCurrentRevisionId()).size());
        assertEquals(1, eventsOf(project.getId()).stream()
                .filter(event -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(event.getAction()))
                .count());
        assertEquals(1, receiptsOf(deliverer.userId()).size());
    }

    /**
     * 在当前测试线程内建立与真实请求一致的会话/组织上下文后调用提交服务。
     * <p>
     * 服务层权限校验（{@code PermissionUtils}）依赖 Shiro Session 中的 {@link SessionUser} 与
     * {@link OrganizationContext} 组织ID；W04.2 不开放 HTTP 提交入口，因此集成测试直接调用服务时
     * 必须显式绑定上下文，并在结束后恢复，避免线程复用造成上下文泄漏。
     */
    private DeliveryRevisionSubmitResponse submitAs(String userId, DeliveryRevisionSubmitRequest request) {
        Subject previousSubject = ThreadContext.getSubject();
        SessionUser sessionUser = new SessionUser();
        sessionUser.setId(userId);
        sessionUser.setOrganizationIds(Set.of(DEFAULT_ORGANIZATION_ID));
        sessionUser.setLastOrganizationId(DEFAULT_ORGANIZATION_ID);
        Subject subject = mock(Subject.class);
        Session session = mock(Session.class);
        when(subject.getSession()).thenReturn(session);
        when(session.getAttribute(SessionConstants.ATTR_USER)).thenReturn(sessionUser);
        ThreadContext.bind(subject);
        OrganizationContext.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        try {
            return deliveryRevisionService.submitRevision(request, userId, DEFAULT_ORGANIZATION_ID);
        } finally {
            OrganizationContext.clear();
            ThreadContext.unbindSubject();
            if (previousSubject != null) {
                ThreadContext.bind(previousSubject);
            }
        }
    }

    private boolean hasCauseMessage(Throwable throwable, String expectedMessage) {
        Throwable current = throwable;
        while (current != null) {
            if (current.getMessage() != null && current.getMessage().contains(expectedMessage)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private List<DeliveryRevision> revisionsOf(String milestoneId) {
        DeliveryRevision example = new DeliveryRevision();
        example.setMilestoneId(milestoneId);
        List<DeliveryRevision> rows = revisionMapper.select(example);
        return rows == null ? List.of() : rows;
    }

    private List<DeliveryRevisionFile> revisionFilesOf(String revisionId) {
        DeliveryRevisionFile example = new DeliveryRevisionFile();
        example.setRevisionId(revisionId);
        List<DeliveryRevisionFile> rows = revisionFileMapper.select(example);
        return rows == null ? List.of() : rows;
    }

    private List<DeliveryEvent> eventsOf(String projectId) {
        DeliveryEvent example = new DeliveryEvent();
        example.setProjectId(projectId);
        List<DeliveryEvent> rows = eventMapper.select(example);
        return rows == null ? List.of() : rows;
    }

    private List<DeliveryReceipt> receiptsOf(String actorId) {
        DeliveryReceipt example = new DeliveryReceipt();
        example.setActorId(actorId);
        List<DeliveryReceipt> rows = receiptMapper.select(example);
        return rows == null ? List.of() : rows;
    }

    private DeliveryMilestone fixtureMilestone(String projectId, String title, String criteria,
            DeliveryMilestoneStatus status, String currentRevisionId, int revisionNo, int lockVersion) {
        long now = System.currentTimeMillis();
        DeliveryMilestone milestone = new DeliveryMilestone();
        milestone.setId(IDGenerator.nextStr());
        milestone.setProjectId(projectId);
        milestone.setTitle(title);
        milestone.setCriteria(criteria);
        milestone.setStatus(status.name());
        milestone.setCurrentRevisionId(currentRevisionId);
        milestone.setAcceptedRevisionId(null);
        milestone.setRevisionNo(revisionNo);
        milestone.setLockVersion(lockVersion);
        milestone.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        applyAudit(milestone, InternalUser.ADMIN.getValue(), now);
        milestoneMapper.insert(milestone);
        milestoneIds.add(milestone.getId());
        return milestone;
    }

    private void applyAudit(BaseModel model, String userId, long now) {
        model.setCreateUser(userId);
        model.setUpdateUser(userId);
        model.setCreateTime(now);
        model.setUpdateTime(now);
    }

    private Customer insertCustomer() {
        long now = System.currentTimeMillis();
        Customer customer = new Customer();
        customer.setId(IDGenerator.nextStr());
        customer.setName("交付提交测试客户-" + customer.getId());
        customer.setOwner(InternalUser.ADMIN.getValue());
        customer.setCollectionTime(now);
        customer.setInSharedPool(false);
        customer.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        customer.setFrozen(false);
        customer.setApprovalStatus(ApprovalStatus.NONE.name());
        customer.setApproved(false);
        customer.setCreateTime(now);
        customer.setUpdateTime(now);
        customer.setCreateUser(InternalUser.ADMIN.getValue());
        customer.setUpdateUser(InternalUser.ADMIN.getValue());
        customerMapper.insert(customer);
        customerIds.add(customer.getId());
        return customer;
    }

    private DeliveryProjectAddResponse createProjectAsAdmin(String customerId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("customerId", customerId);
        body.put("name", "招新海报");
        MvcResult result = postAsAdmin(PROJECT_ADD, body).andExpect(status().isOk()).andReturn();
        DeliveryProjectAddResponse data = getResultData(result, DeliveryProjectAddResponse.class);
        projectIds.add(data.getId());
        return data;
    }

    private void saveMembers(String projectId, int expectedVersion, List<Map<String, String>> members)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("projectId", projectId);
        body.put("expectedVersion", expectedVersion);
        body.put("members", members);
        postAsAdmin(MEMBERS, body).andExpect(status().isOk());
    }

    private String addMilestone(String projectId, String title, String criteria) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("projectId", projectId);
        body.put("title", title);
        body.put("criteria", criteria);
        MvcResult result = postAsAdmin(MILESTONE_ADD, body).andExpect(status().isOk()).andReturn();
        String id = getResultData(result, DeliveryMilestoneAddResponse.class).getId();
        milestoneIds.add(id);
        return id;
    }

    private org.springframework.test.web.servlet.ResultActions postAsAdmin(String url, Object body)
            throws Exception {
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.post(url)
                .header(SessionConstants.HEADER_TOKEN, adminAuthInfo.getSessionId())
                .header(SessionConstants.CSRF_TOKEN, adminAuthInfo.getCsrfToken())
                .header("Organization-Id", DEFAULT_ORGANIZATION_ID)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "zh-CN")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.toJSONString(body));
        return mockMvc.perform(builder).andExpect(content().contentType(MediaType.APPLICATION_JSON));
    }

    private Map<String, String> member(String userId, String role) {
        Map<String, String> member = new HashMap<>();
        member.put("userId", userId);
        member.put("role", role);
        return member;
    }

    private DeliveryRevisionSubmitRequest submitRequest(String milestoneId, int expectedVersion, String summary,
            List<String> tempFileIds, String requestId) {
        DeliveryRevisionSubmitRequest request = new DeliveryRevisionSubmitRequest();
        request.setMilestoneId(milestoneId);
        request.setExpectedVersion(expectedVersion);
        request.setSummary(summary);
        request.setTempFileIds(new ArrayList<>(tempFileIds));
        request.setRequestId(requestId);
        return request;
    }

    private TestUser createUser(String name, String... permissions) throws Exception {
        String userId = IDGenerator.nextStr();
        String roleId = IDGenerator.nextStr();
        long now = System.currentTimeMillis();

        Role role = new Role();
        role.setId(roleId);
        role.setName("delivery_submit_it_" + roleId);
        role.setInternal(false);
        role.setDataScope("ALL");
        role.setDescription("delivery submit integration test role");
        role.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        applyAudit(role, InternalUser.ADMIN.getValue(), now);
        roleMapper.insert(role);

        User user = new User();
        user.setId(userId);
        user.setName(name);
        user.setEmail(userId + "@delivery-it.test");
        user.setPhone("13800000000");
        user.setPassword(CodingUtils.md5(DEFAULT_USER_PASSWORD));
        user.setGender(false);
        user.setLanguage("zh_CN");
        user.setLastOrganizationId(DEFAULT_ORGANIZATION_ID);
        applyAudit(user, InternalUser.ADMIN.getValue(), now);
        userMapper.insert(user);
        userIds.add(userId);
        roleIdByUserId.put(userId, roleId);

        UserRole userRole = new UserRole();
        userRole.setId(IDGenerator.nextStr());
        userRole.setRoleId(roleId);
        userRole.setUserId(userId);
        applyAudit(userRole, InternalUser.ADMIN.getValue(), now);
        userRoleMapper.insert(userRole);

        OrganizationUser organizationUser = new OrganizationUser();
        organizationUser.setId(IDGenerator.nextStr());
        organizationUser.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        organizationUser.setDepartmentId("100001");
        organizationUser.setUserId(userId);
        organizationUser.setEnable(true);
        applyAudit(organizationUser, InternalUser.ADMIN.getValue(), now);
        organizationUserMapper.insert(organizationUser);

        for (String permission : permissions) {
            if (!grantedPermissions.add(userId + ":" + permission)) {
                continue;
            }
            RolePermission rolePermission = new RolePermission();
            rolePermission.setId(IDGenerator.nextStr());
            rolePermission.setRoleId(roleId);
            rolePermission.setPermissionId(permission);
            rolePermissionMapper.insert(rolePermission);
        }
        permissionCache.clearCache(userId, DEFAULT_ORGANIZATION_ID);
        AuthInfo auth = initAuthInfo(userId, DEFAULT_USER_PASSWORD);
        return new TestUser(userId, roleId, auth);
    }

    private record TestUser(String userId, String roleId, AuthInfo auth) {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureConfig {

        @Bean
        FixtureRevisionFileBinder fixtureRevisionFileBinder(JdbcTemplate jdbcTemplate) {
            return new FixtureRevisionFileBinder(jdbcTemplate);
        }
    }

    /**
     * 附件绑定测试夹具：在提交事务内为每个临时文件写入一条版本附件记录；可切换为写入后抛错以验证整体回滚。
     */
    static class FixtureRevisionFileBinder implements DeliveryRevisionFileBinder {

        private static final String INSERT_SQL = "INSERT INTO delivery_revision_file "
                + "(id, revision_id, attachment_id, source_temp_id, file_name, size, sha256, organization_id, "
                + "create_time, update_time, create_user, update_user) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";

        private final JdbcTemplate jdbcTemplate;
        private volatile boolean failAfterPersist;

        FixtureRevisionFileBinder(JdbcTemplate jdbcTemplate) {
            this.jdbcTemplate = jdbcTemplate;
        }

        @Override
        public List<DeliveryRevisionFile> bind(BindCommand command) {
            long now = command.submitTime();
            List<DeliveryRevisionFile> rows = new ArrayList<>();
            int index = 0;
            for (String tempFileId : command.tempFileIds()) {
                DeliveryRevisionFile row = new DeliveryRevisionFile();
                row.setId(IDGenerator.nextStr());
                row.setRevisionId(command.revisionId());
                row.setAttachmentId(IDGenerator.nextStr());
                row.setSourceTempId(tempFileId);
                row.setFileName("fixture-" + tempFileId + ".pdf");
                row.setSize(1024L + index);
                row.setSha256(DeliveryPayloadHasher.sha256Hex(tempFileId));
                row.setOrganizationId(command.organizationId());
                row.setCreateTime(now);
                row.setUpdateTime(now);
                row.setCreateUser(command.operatorId());
                row.setUpdateUser(command.operatorId());
                jdbcTemplate.update(INSERT_SQL, row.getId(), row.getRevisionId(), row.getAttachmentId(),
                        row.getSourceTempId(), row.getFileName(), row.getSize(), row.getSha256(),
                        row.getOrganizationId(), row.getCreateTime(), row.getUpdateTime(), row.getCreateUser(),
                        row.getUpdateUser());
                rows.add(row);
                index++;
            }
            if (failAfterPersist) {
                throw new IllegalStateException("fixture revision file binding failure");
            }
            return rows;
        }
    }
}

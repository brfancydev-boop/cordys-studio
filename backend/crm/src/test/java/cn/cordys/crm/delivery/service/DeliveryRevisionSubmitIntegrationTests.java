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
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.domain.Role;
import cn.cordys.crm.system.domain.RolePermission;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.domain.UserRole;
import cn.cordys.crm.system.dto.request.UploadTransferRequest;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.FileAccessTokenUtils;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import jakarta.annotation.Resource;
import jakarta.servlet.http.Cookie;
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
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.nio.charset.StandardCharsets;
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
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
 * W04.3 提交命令与版本附件绑定的服务层集成测试（真实 MySQL/Redis 容器 + 完整应用上下文 + 真实临时文件上传）。
 * <p>
 * 临时文件通过真实 {@code POST /attachment/upload/temp} 上传，提交走生产 {@link DeliveryRevisionFileBinderImpl}
 * （{@code appendTemp} 转正 + {@code delivery_revision_file} 落库）；{@link FixtureRevisionFileBinder} 仅作为
 * {@code @Primary} 包装层，用于在真实绑定完成后注入故障验证整体回滚。覆盖：首次提交落库字段与锁序结果、
 * 附件权限独立分支的预览/下载、已提交版本附件的写保护、无效/过期/他人/已用/已转正/超量临时文件拒绝且无部分成功、
 * 同键同载荷回放（优先于临时文件失效）、同键异载荷 409/101409、回执存在后撤权不回放、重交生成 V2 并沿用冻结标准、
 * 文件绑定失败整体回滚及同请求重试成功、缺可用验收人/过期版本无写入、同键并发提交只产生一条版本/事件/回执。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(DeliveryRevisionSubmitIntegrationTests.FixtureConfig.class)
@Tag("integration")
class DeliveryRevisionSubmitIntegrationTests extends BaseTest {

    private static final String PROJECT_ADD = "/delivery/project/add";
    private static final String MEMBERS = "/delivery/project/members";
    private static final String MILESTONE_ADD = "/delivery/milestone/add";
    private static final String UPLOAD_TEMP = "/attachment/upload/temp";
    private static final String PREVIEW = "/attachment/preview/";
    private static final String DOWNLOAD = "/attachment/download/";
    private static final String TEMP_OWNER_PREFIX = "attachment:temp:owner:";
    private static final byte[] PDF_CONTENT = "%PDF-1.4 delivery integration test".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG_CONTENT = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02,
            0x03};

    @Resource
    private DeliveryRevisionService deliveryRevisionService;
    @Resource
    private FixtureRevisionFileBinder fixtureBinder;
    @Resource
    private AttachmentService attachmentService;
    @Resource
    private DeliveryAttachmentPermissionService deliveryAttachmentPermissionService;
    @Resource
    private BaseMapper<Attachment> attachmentMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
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
    private final List<String> uploadedTempIds = new ArrayList<>();

    @BeforeEach
    void resetFixtureBinder() {
        fixtureBinder.failAfterPersist = false;
        fixtureBinder.lastRows = List.of();
    }

    @AfterEach
    void cleanUpTestData() {
        fixtureBinder.failAfterPersist = false;
        fixtureBinder.lastRows = List.of();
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
                    List<DeliveryRevisionFile> revisionFiles = revisionFileMapper.select(fileExample);
                    if (revisionFiles != null) {
                        for (DeliveryRevisionFile file : revisionFiles) {
                            if (file.getAttachmentId() != null) {
                                attachmentMapper.deleteByPrimaryKey(file.getAttachmentId());
                            }
                        }
                    }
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
        uploadedTempIds.forEach(id -> stringRedisTemplate.delete(TEMP_OWNER_PREFIX + id));
        uploadedTempIds.clear();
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
        String temp1 = uploadPdf(deliverer.auth(), "招新海报.pdf");
        String temp2 = uploadPng(deliverer.auth(), "预览图.png");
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
        assertEquals("招新海报.pdf", response.getFiles().get(0).getFileName());
        assertEquals((long) PDF_CONTENT.length, response.getFiles().get(0).getSize());
        assertEquals(DeliveryPayloadHasher.sha256Hex(PDF_CONTENT), response.getFiles().get(0).getSha256());
        assertEquals("预览图.png", response.getFiles().get(1).getFileName());
        assertEquals((long) PNG_CONTENT.length, response.getFiles().get(1).getSize());
        assertEquals(DeliveryPayloadHasher.sha256Hex(PNG_CONTENT), response.getFiles().get(1).getSha256());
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
            Attachment attachment = attachmentMapper.selectByPrimaryKey(file.getAttachmentId());
            assertNotNull(attachment);
            assertEquals(DEFAULT_ORGANIZATION_ID, attachment.getOrganizationId());
            assertEquals(response.getRevisionId(), attachment.getResourceId());
            assertEquals(file.getFileName(), attachment.getName());
            assertEquals(file.getSize(), attachment.getSize());
            assertEquals("LOCAL", attachment.getStorage());
            assertEquals(deliverer.userId(), attachment.getCreateUser());
        });
        assertEquals(Set.of("pdf", "png"), files.stream()
                .map(file -> attachmentMapper.selectByPrimaryKey(file.getAttachmentId()).getType())
                .collect(Collectors.toSet()));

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

        // 同键同载荷重放：即使临时文件已过期（删除归属键），仍返回原版本引用，不新增版本/文件/事件/回执
        stringRedisTemplate.delete(TEMP_OWNER_PREFIX + temp1);
        stringRedisTemplate.delete(TEMP_OWNER_PREFIX + temp2);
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

        // 新请求号但过期状态/锁版本：临时文件有效时才会走到状态校验 → 409，不产生新记录
        String staleTemp = uploadPdf(deliverer.auth(), "重复提交.pdf");
        DeliveryRevisionSubmitRequest stale = submitRequest(milestoneId, 0, "重复提交说明",
                List.of(staleTemp), "req-" + IDGenerator.nextStr());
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
        String tempId = uploadPdf(deliverer.auth(), "首次提交.pdf");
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

        // 负责人（管理员）不是交付成员：403 动作不允许（用其本人上传的临时文件通过锁前校验）
        String ownerTemp = uploadPdf(adminAuthInfo, "负责人提交.pdf");
        GenericException ownerSubmit = assertThrows(GenericException.class,
                () -> submitAs(InternalUser.ADMIN.getValue(),
                        submitRequest(milestoneId, 0, "负责人提交", List.of(ownerTemp),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.FORBIDDEN, ownerSubmit.getErrorCode());
        assertEquals("当前操作不允许", ownerSubmit.getMessage());

        // 验收人尝试提交：403 动作不允许
        String reviewerTemp = uploadPdf(reviewer.auth(), "验收人提交.pdf");
        GenericException reviewerSubmit = assertThrows(GenericException.class,
                () -> submitAs(reviewer.userId(),
                        submitRequest(milestoneId, 0, "验收人提交", List.of(reviewerTemp),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.FORBIDDEN, reviewerSubmit.getErrorCode());
        assertEquals("当前操作不允许", reviewerSubmit.getMessage());

        // 非成员尝试提交：403 通用不可见文案（不泄漏项目/里程碑）
        String outsiderTemp = uploadPdf(outsider.auth(), "非成员提交.pdf");
        GenericException outsiderSubmit = assertThrows(GenericException.class,
                () -> submitAs(outsider.userId(),
                        submitRequest(milestoneId, 0, "非成员提交", List.of(outsiderTemp),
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

        String tempId = uploadPdf(deliverer.auth(), "V2-招新海报.pdf");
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
        List<DeliveryRevisionFile> v2Files = revisionFilesOf(response.getRevisionId());
        assertEquals(1, v2Files.size());
        DeliveryRevisionFile v2File = v2Files.get(0);
        assertEquals(tempId, v2File.getSourceTempId());
        assertEquals("V2-招新海报.pdf", v2File.getFileName());
        assertEquals((long) PDF_CONTENT.length, v2File.getSize());
        assertEquals(DeliveryPayloadHasher.sha256Hex(PDF_CONTENT), v2File.getSha256());
        assertEquals(response.getFiles().get(0).getAttachmentId(), v2File.getAttachmentId());
        Attachment v2Attachment = attachmentMapper.selectByPrimaryKey(v2File.getAttachmentId());
        assertNotNull(v2Attachment);
        assertEquals(response.getRevisionId(), v2Attachment.getResourceId());
        assertEquals("V2-招新海报.pdf", v2Attachment.getName());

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
        String temp1 = uploadPdf(deliverer.auth(), "回滚一.pdf");
        String temp2 = uploadPng(deliverer.auth(), "回滚二.png");
        String requestId = "req-" + IDGenerator.nextStr();
        DeliveryRevisionSubmitRequest request = submitRequest(milestoneId, 0, "回滚验证提交",
                List.of(temp1, temp2), requestId);

        fixtureBinder.failAfterPersist = true;
        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> submitAs(deliverer.userId(), request));
        assertTrue(hasCauseMessage(failure, "fixture revision file binding failure"));

        // 真实绑定已写入版本附件与正式附件记录后抛错：里程碑条件更新、版本、版本附件、正式附件、事件、回执必须全部回滚
        assertEquals(2, fixtureBinder.lastRows.size());
        for (DeliveryRevisionFile row : fixtureBinder.lastRows) {
            assertNull(attachmentMapper.selectByPrimaryKey(row.getAttachmentId()));
        }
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
        List<DeliveryRevisionFile> retriedFiles = revisionFilesOf(response.getRevisionId());
        assertEquals(2, retriedFiles.size());
        assertEquals(Set.of(temp1, temp2), retriedFiles.stream()
                .map(DeliveryRevisionFile::getSourceTempId).collect(Collectors.toSet()));
        assertEquals(Set.of("回滚一.pdf", "回滚二.png"), retriedFiles.stream()
                .map(DeliveryRevisionFile::getFileName).collect(Collectors.toSet()));
        retriedFiles.forEach(file -> {
            Attachment attachment = attachmentMapper.selectByPrimaryKey(file.getAttachmentId());
            assertNotNull(attachment);
            assertEquals(response.getRevisionId(), attachment.getResourceId());
        });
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

        String noReviewerTemp = uploadPdf(deliverer.auth(), "无验收人.pdf");
        GenericException noReviewer = assertThrows(GenericException.class,
                () -> submitAs(deliverer.userId(),
                        submitRequest(milestoneId, 0, "无验收人提交", List.of(noReviewerTemp),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.CONFLICT, noReviewer.getErrorCode());
        assertEquals("没有可用的验收人，请先由负责人配置验收人", noReviewer.getMessage());
        assertEquals(DeliveryMilestoneStatus.OPEN.name(),
                milestoneMapper.selectByPrimaryKey(milestoneId).getStatus());
        assertTrue(revisionsOf(milestoneId).isEmpty());

        saveMembers(project.getId(), 1, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String staleTemp = uploadPdf(deliverer.auth(), "过期版本.pdf");
        GenericException stale = assertThrows(GenericException.class,
                () -> submitAs(deliverer.userId(),
                        submitRequest(milestoneId, 5, "过期版本提交", List.of(staleTemp),
                                "req-" + IDGenerator.nextStr())));
        assertSame(CrmHttpResultCode.CONFLICT, stale.getErrorCode());
        assertEquals("页面数据已过期，请刷新后重试", stale.getMessage());
        assertEquals(0, milestoneMapper.selectByPrimaryKey(milestoneId).getLockVersion());
        assertTrue(revisionsOf(milestoneId).isEmpty());
        assertTrue(receiptsOf(deliverer.userId()).isEmpty());
        assertEquals(0, eventsOf(project.getId()).stream()
                .filter(event -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(event.getAction()))
                .count());

        String finalTemp = uploadPdf(deliverer.auth(), "补齐验收人.pdf");
        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(),
                submitRequest(milestoneId, 0, "补齐验收人后提交", List.of(finalTemp),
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
        String tempId = uploadPdf(deliverer.auth(), "并发同键.pdf");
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

    @Test
    void submitRejectsInvalidExpiredForeignAndUnknownTempFilesWithoutWrites() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-校验提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-校验验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");
        int baseEventCount = eventsOf(project.getId()).size();

        // 扩展名伪装为 pdf 但文件头不是 PDF：按格式无效拒绝
        String fakePdf = uploadTemp(deliverer.auth(), "fake.pdf", MediaType.APPLICATION_PDF_VALUE,
                "not a pdf".getBytes(StandardCharsets.UTF_8));
        expectSubmissionError(deliverer.userId(),
                submitRequest(milestoneId, 0, "非法内容提交", List.of(fakePdf), "req-" + IDGenerator.nextStr()),
                CrmHttpResultCode.VALIDATE_FAILED, "仅支持 PDF、PNG 格式的有效文件");

        // 未上传过或已过期的临时文件
        String unknown = "tmp" + IDGenerator.nextStr();
        expectSubmissionError(deliverer.userId(),
                submitRequest(milestoneId, 0, "未知文件提交", List.of(unknown), "req-" + IDGenerator.nextStr()),
                CrmHttpResultCode.VALIDATE_FAILED, "临时文件不存在或已失效，请重新上传");
        String expired = uploadPdf(deliverer.auth(), "过期.pdf");
        stringRedisTemplate.delete(TEMP_OWNER_PREFIX + expired);
        expectSubmissionError(deliverer.userId(),
                submitRequest(milestoneId, 0, "过期文件提交", List.of(expired), "req-" + IDGenerator.nextStr()),
                CrmHttpResultCode.VALIDATE_FAILED, "临时文件不存在或已失效，请重新上传");

        // 他人上传的临时文件
        String foreign = uploadPdf(reviewer.auth(), "他人文件.pdf");
        expectSubmissionError(deliverer.userId(),
                submitRequest(milestoneId, 0, "他人文件提交", List.of(foreign), "req-" + IDGenerator.nextStr()),
                CrmHttpResultCode.FORBIDDEN, "无权使用该文件");

        // 所有失败都未留下版本、事件、回执或里程碑状态变化
        DeliveryMilestone milestone = milestoneMapper.selectByPrimaryKey(milestoneId);
        assertEquals(DeliveryMilestoneStatus.OPEN.name(), milestone.getStatus());
        assertNull(milestone.getCurrentRevisionId());
        assertNull(milestone.getAcceptedRevisionId());
        assertEquals(0, milestone.getRevisionNo());
        assertEquals(0, milestone.getLockVersion());
        assertTrue(revisionsOf(milestoneId).isEmpty());
        assertTrue(receiptsOf(deliverer.userId()).isEmpty());
        assertEquals(baseEventCount, eventsOf(project.getId()).size());
        assertEquals(0, eventsOf(project.getId()).stream()
                .filter(event -> DeliveryEventAction.REVISION_SUBMITTED.name().equals(event.getAction()))
                .count());
    }

    @Test
    void submitRejectsPromotedAttachmentConsumedTempAndTooManyFiles() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-复用提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-复用验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");

        String temp = uploadPdf(deliverer.auth(), "首版.pdf");
        String firstRequestId = "req-" + IDGenerator.nextStr();
        DeliveryRevisionSubmitResponse first = submitAs(deliverer.userId(),
                submitRequest(milestoneId, 0, "首次提交", List.of(temp), firstRequestId));
        assertEquals(Boolean.FALSE, first.getReplayed());
        String revisionId = first.getRevisionId();
        String attachmentId = first.getFiles().get(0).getAttachmentId();
        int baseEventCount = eventsOf(project.getId()).size();

        // 已转正附件 ID 不能作为临时文件再次提交
        expectSubmissionError(deliverer.userId(),
                submitRequest(milestoneId, 1, "复用正式附件", List.of(attachmentId),
                        "req-" + IDGenerator.nextStr()),
                CrmHttpResultCode.VALIDATE_FAILED, "文件已被使用或不是临时文件，请重新上传");
        // 已绑定到历史版本的临时文件不能被新请求再次使用
        expectSubmissionError(deliverer.userId(),
                submitRequest(milestoneId, 1, "复用已用临时文件", List.of(temp),
                        "req-" + IDGenerator.nextStr()),
                CrmHttpResultCode.VALIDATE_FAILED, "文件已被使用或不是临时文件，请重新上传");
        // 每版本最多 5 个文件
        List<String> sixFiles = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            sixFiles.add(uploadPdf(deliverer.auth(), "批量-" + i + ".pdf"));
        }
        expectSubmissionError(deliverer.userId(),
                submitRequest(milestoneId, 1, "超量提交", sixFiles, "req-" + IDGenerator.nextStr()),
                CrmHttpResultCode.VALIDATE_FAILED, "每个版本最多上传5个文件");

        // 拒绝不产生部分成功记录：版本、文件、事件、回执与里程碑均保持首次提交结果
        assertEquals(1, revisionsOf(milestoneId).size());
        assertEquals(revisionId, revisionsOf(milestoneId).get(0).getId());
        assertEquals(1, revisionFilesOf(revisionId).size());
        assertEquals(attachmentId, revisionFilesOf(revisionId).get(0).getAttachmentId());
        assertEquals(1, receiptsOf(deliverer.userId()).size());
        assertEquals(firstRequestId, receiptsOf(deliverer.userId()).get(0).getRequestId());
        assertEquals(baseEventCount, eventsOf(project.getId()).size());
        DeliveryMilestone milestone = milestoneMapper.selectByPrimaryKey(milestoneId);
        assertEquals(DeliveryMilestoneStatus.IN_REVIEW.name(), milestone.getStatus());
        assertEquals(revisionId, milestone.getCurrentRevisionId());
        assertEquals(1, milestone.getRevisionNo());
        assertEquals(1, milestone.getLockVersion());
    }

    @Test
    void attachmentPreviewAndDownloadEnforceRevisionPermissionAndAllowOwnerAndMembers() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-权限成员乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-权限验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        TestUser outsider = createUser("交付-权限非成员丁", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        TestUser revoked = createUser("交付-权限撤销成员戊", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        TestUser restricted = createUser("交付-权限客户不可读己", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name()),
                member(revoked.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(restricted.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");
        String tempId = uploadPdf(deliverer.auth(), "权限测试.pdf");
        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(),
                submitRequest(milestoneId, 0, "附件权限提交", List.of(tempId), "req-" + IDGenerator.nextStr()));
        String revisionId = response.getRevisionId();
        String attachmentId = response.getFiles().get(0).getAttachmentId();

        // 撤销成员：移除 revoked（保留验收人）；随后移除 restricted 的客户读权限
        saveMembers(project.getId(), 1, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name()),
                member(restricted.userId(), DeliveryMemberRole.DELIVERER.name())));
        RolePermission restrictedRead = new RolePermission();
        restrictedRead.setRoleId(restricted.roleId());
        restrictedRead.setPermissionId(PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        rolePermissionMapper.delete(restrictedRead);
        permissionCache.clearCache(restricted.userId(), DEFAULT_ORGANIZATION_ID);

        // 负责人（管理员）、交付成员、验收人可预览/下载且内容与原件一致
        for (AuthInfo auth : List.of(adminAuthInfo, deliverer.auth(), reviewer.auth())) {
            MvcResult preview = getAs(auth, PREVIEW + attachmentId);
            assertEquals(200, preview.getResponse().getStatus());
            assertArrayEquals(PDF_CONTENT, preview.getResponse().getContentAsByteArray());
            MvcResult download = getAs(auth, DOWNLOAD + attachmentId);
            assertEquals(200, download.getResponse().getStatus());
            assertArrayEquals(PDF_CONTENT, download.getResponse().getContentAsByteArray());
        }

        // 非成员、已撤销成员、客户不可读成员、未知附件均返回 403
        for (AuthInfo auth : List.of(outsider.auth(), revoked.auth(), restricted.auth())) {
            assertEquals(403, getAs(auth, PREVIEW + attachmentId).getResponse().getStatus());
            assertEquals(403, getAs(auth, DOWNLOAD + attachmentId).getResponse().getStatus());
        }
        assertEquals(403, getAs(deliverer.auth(), PREVIEW + "unknown" + IDGenerator.nextStr())
                .getResponse().getStatus());
        assertEquals(403, getAs(deliverer.auth(), DOWNLOAD + "unknown" + IDGenerator.nextStr())
                .getResponse().getStatus());

        // 跨组织与未知用户直接调用权限分支同样 403 不可见
        GenericException foreignOrg = assertThrows(GenericException.class,
                () -> deliveryAttachmentPermissionService.checkRevisionReadPermission(revisionId, "other-org",
                        deliverer.userId()));
        assertSame(CrmHttpResultCode.FORBIDDEN, foreignOrg.getErrorCode());
        assertEquals("资源不存在或无权访问", foreignOrg.getMessage());
        GenericException ghost = assertThrows(GenericException.class,
                () -> deliveryAttachmentPermissionService.checkRevisionReadPermission(revisionId,
                        DEFAULT_ORGANIZATION_ID, "ghost-user"));
        assertSame(CrmHttpResultCode.FORBIDDEN, ghost.getErrorCode());
        assertEquals("资源不存在或无权访问", ghost.getMessage());
    }

    @Test
    void submittedRevisionAttachmentsAreImmutableAcrossGenericAttachmentPaths() throws Exception {
        Customer customer = insertCustomer();
        DeliveryProjectAddResponse project = createProjectAsAdmin(customer.getId());
        TestUser deliverer = createUser("交付-写保护提交人乙", PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                PermissionConstants.DELIVERY_SUBMIT);
        TestUser reviewer = createUser("交付-写保护验收人丙", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        saveMembers(project.getId(), 0, List.of(
                member(deliverer.userId(), DeliveryMemberRole.DELIVERER.name()),
                member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name())));
        String milestoneId = addMilestone(project.getId(), "招新海报 V1", "日期与报名页一致");
        String tempId = uploadPdf(deliverer.auth(), "不可变附件.pdf");
        DeliveryRevisionSubmitResponse response = submitAs(deliverer.userId(),
                submitRequest(milestoneId, 0, "写保护提交", List.of(tempId), "req-" + IDGenerator.nextStr()));
        String revisionId = response.getRevisionId();
        String attachmentId = response.getFiles().get(0).getAttachmentId();

        // 通用删除路径（按 ID 删除）拒绝
        GenericException delete = assertThrows(GenericException.class,
                () -> withSessionAs(deliverer.userId(), () -> {
                    attachmentService.delete(attachmentId);
                    return null;
                }));
        assertImmutable(delete);

        // 业务数据清理路径拒绝
        GenericException cleanup = assertThrows(GenericException.class,
                () -> attachmentService.deleteForResourceCleanup(attachmentId));
        assertImmutable(cleanup);

        // 普通字段保存/转存路径以 revisionId 为目标时拒绝（不替换、不删除版本附件）
        GenericException process = assertThrows(GenericException.class,
                () -> attachmentService.processTemp(new UploadTransferRequest(DEFAULT_ORGANIZATION_ID, revisionId,
                        deliverer.userId(), List.of("tmp" + IDGenerator.nextStr()))));
        assertImmutable(process);

        // 业务复制路径不能把版本附件复制/挂到其他资源
        GenericException copy = assertThrows(GenericException.class,
                () -> attachmentService.batchCopyOfIdMap(Map.of(attachmentId, "copy-" + IDGenerator.nextStr()),
                        "target-resource", deliverer.userId()));
        assertImmutable(copy);

        // 附件与版本绑定保持不变且仍可按权限读取
        Attachment reloaded = attachmentMapper.selectByPrimaryKey(attachmentId);
        assertNotNull(reloaded);
        assertEquals(revisionId, reloaded.getResourceId());
        assertEquals(DEFAULT_ORGANIZATION_ID, reloaded.getOrganizationId());
        assertEquals(attachmentId, revisionFilesOf(revisionId).get(0).getAttachmentId());
        MvcResult preview = getAs(deliverer.auth(), PREVIEW + attachmentId);
        assertEquals(200, preview.getResponse().getStatus());
        assertArrayEquals(PDF_CONTENT, preview.getResponse().getContentAsByteArray());
    }

    private void assertImmutable(GenericException exception) {
        assertSame(CrmHttpResultCode.FORBIDDEN, exception.getErrorCode());
        assertEquals("已提交版本的文件不能修改或删除", exception.getMessage());
    }

    private GenericException expectSubmissionError(String userId, DeliveryRevisionSubmitRequest request,
            CrmHttpResultCode expectedCode, String expectedMessage) {
        GenericException error = assertThrows(GenericException.class, () -> submitAs(userId, request));
        assertSame(expectedCode, error.getErrorCode());
        assertEquals(expectedMessage, error.getMessage());
        return error;
    }

    private String uploadPdf(AuthInfo auth, String fileName) throws Exception {
        return uploadTemp(auth, fileName, MediaType.APPLICATION_PDF_VALUE, PDF_CONTENT);
    }

    private String uploadPng(AuthInfo auth, String fileName) throws Exception {
        return uploadTemp(auth, fileName, MediaType.IMAGE_PNG_VALUE, PNG_CONTENT);
    }

    private String uploadTemp(AuthInfo auth, String fileName, String contentType, byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", fileName, contentType, content);
        MockMultipartHttpServletRequestBuilder builder = MockMvcRequestBuilders.multipart(UPLOAD_TEMP);
        builder.file(file);
        builder.header(SessionConstants.HEADER_TOKEN, auth.getSessionId())
                .header(SessionConstants.CSRF_TOKEN, auth.getCsrfToken())
                .header("Organization-Id", DEFAULT_ORGANIZATION_ID)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "zh-CN");
        MvcResult result = mockMvc.perform(builder).andExpect(status().isOk()).andReturn();
        List<String> tempIds = getResultDataArray(result, String.class);
        assertNotNull(tempIds);
        assertEquals(1, tempIds.size());
        String tempId = tempIds.get(0);
        assertNotNull(tempId);
        uploadedTempIds.add(tempId);
        return tempId;
    }

    private MvcResult getAs(AuthInfo auth, String url) throws Exception {
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.get(url)
                .header(SessionConstants.HEADER_TOKEN, auth.getSessionId())
                .header(SessionConstants.CSRF_TOKEN, auth.getCsrfToken())
                .header("Organization-Id", DEFAULT_ORGANIZATION_ID)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "zh-CN")
                .cookie(new Cookie("F_A_TOKEN", FileAccessTokenUtils.generateToken(auth.getSessionId())));
        return mockMvc.perform(builder).andReturn();
    }

    /**
     * 在当前测试线程内建立与真实请求一致的会话/组织上下文后调用提交服务。
     * <p>
     * 服务层权限校验（{@code PermissionUtils}）依赖 Shiro Session 中的 {@link SessionUser} 与
     * {@link OrganizationContext} 组织ID；W04.4 才开放 HTTP 提交入口，因此集成测试直接调用服务时
     * 必须显式绑定上下文，并在结束后恢复，避免线程复用造成上下文泄漏。
     */
    private DeliveryRevisionSubmitResponse submitAs(String userId, DeliveryRevisionSubmitRequest request) {
        return withSessionAs(userId, () -> deliveryRevisionService.submitRevision(request, userId,
                DEFAULT_ORGANIZATION_ID));
    }

    private <T> T withSessionAs(String userId, Supplier<T> action) {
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
            return action.get();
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
        @Primary
        FixtureRevisionFileBinder fixtureRevisionFileBinder(DeliveryRevisionFileBinderImpl delegate) {
            return new FixtureRevisionFileBinder(delegate);
        }
    }

    /**
     * 附件绑定测试夹具：委托生产 {@link DeliveryRevisionFileBinderImpl} 完成真实转正与落库，
     * 可切换为绑定写入后抛错以验证提交事务整体回滚。
     */
    static class FixtureRevisionFileBinder implements DeliveryRevisionFileBinder {

        private final DeliveryRevisionFileBinderImpl delegate;
        private volatile boolean failAfterPersist;
        private volatile List<DeliveryRevisionFile> lastRows = List.of();

        FixtureRevisionFileBinder(DeliveryRevisionFileBinderImpl delegate) {
            this.delegate = delegate;
        }

        @Override
        public List<DeliveryRevisionFile> bind(BindCommand command) {
            List<DeliveryRevisionFile> rows = delegate.bind(command);
            lastRows = List.copyOf(rows);
            if (failAfterPersist) {
                throw new IllegalStateException("fixture revision file binding failure");
            }
            return rows;
        }
    }
}

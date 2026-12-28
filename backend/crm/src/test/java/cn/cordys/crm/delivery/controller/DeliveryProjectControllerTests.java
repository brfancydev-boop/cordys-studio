package cn.cordys.crm.delivery.controller;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModel;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CodingUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.delivery.constants.DeliveryEventAction;
import cn.cordys.crm.delivery.constants.DeliveryMemberRole;
import cn.cordys.crm.delivery.constants.DeliveryMilestoneStatus;
import cn.cordys.crm.delivery.constants.DeliveryProjectStatus;
import cn.cordys.crm.delivery.domain.DeliveryEvent;
import cn.cordys.crm.delivery.domain.DeliveryMember;
import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.dto.response.DeliveryMemberSaveResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryMilestoneAddResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectAddResponse;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectListResponse;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.domain.Role;
import cn.cordys.crm.system.domain.RolePermission;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.domain.UserRole;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionConstants;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * W03.4 交付项目创建与按客户查询的集成测试（真实 MySQL/Redis 容器 + 完整应用上下文）。
 * <p>
 * 覆盖：创建项目绑定会话负责人与组织、名称/客户校验边界、公海/跨组织/不可读客户拒绝、权限位缺失 403、
 * 列表按成员范围过滤（负责人/成员可见、非成员空结果且不泄漏名称与数量）、关键字与分页、里程碑计数、
 * 成员替换的负责人/版本/清单规则。测试数据均在本用例内创建并在 {@link #cleanUpTestData()} 清理。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class DeliveryProjectControllerTests extends BaseTest {

    private static final String PROJECT_BASE = "/delivery/project";
    private static final String ADD = PROJECT_BASE + "/add";
    private static final String PAGE = PROJECT_BASE + "/page";
    private static final String MEMBERS = PROJECT_BASE + "/members";
    private static final String MESSAGE_INVISIBLE = "资源不存在或无权访问";
    private static final String MESSAGE_ACTION_FORBIDDEN = "当前操作不允许";
    private static final String MESSAGE_IN_POOL = "公海客户不能创建交付项目";
    private static final String MESSAGE_VERSION_STALE = "页面数据已过期，请刷新后重试";

    @Resource
    private JdbcTemplate jdbcTemplate;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<DeliveryProject> projectMapper;
    @Resource
    private BaseMapper<DeliveryMember> memberMapper;
    @Resource
    private BaseMapper<DeliveryMilestone> milestoneMapper;
    @Resource
    private BaseMapper<DeliveryEvent> eventMapper;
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
    private final List<String> userIds = new ArrayList<>();
    private final Map<String, String> roleIdByUserId = new LinkedHashMap<>();
    private final Set<String> grantedPermissions = new HashSet<>();

    @AfterEach
    void cleanUpTestData() {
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
        projectIds.clear();
        customerIds.forEach(customerMapper::deleteByPrimaryKey);
        customerIds.clear();
        for (String userId : userIds) {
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
        userIds.clear();
        roleIdByUserId.clear();
        grantedPermissions.clear();
    }

    @Test
    void freshDatabaseAppliesDeliveryMigrationsAndDetailTabInit() {
        Integer initParamCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys_parameter WHERE param_key = ? AND param_value = ?",
                Integer.class, "init.delivery.detail.tab", "done");
        assertEquals(1, initParamCount);

        Integer adminPermissionCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys_role_permission WHERE role_id = ? AND permission_id IN (?,?,?,?,?)",
                Integer.class, "org_admin",
                PermissionConstants.DELIVERY_READ, PermissionConstants.DELIVERY_ADD,
                PermissionConstants.DELIVERY_UPDATE, PermissionConstants.DELIVERY_SUBMIT,
                PermissionConstants.DELIVERY_REVIEW);
        assertEquals(5, adminPermissionCount);

        Integer tableCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM information_schema.tables WHERE table_schema = DATABASE() "
                        + "AND table_name IN (?,?,?,?,?,?,?,?)",
                Integer.class, "delivery_project", "delivery_member", "delivery_milestone",
                "delivery_revision", "delivery_revision_file", "delivery_decision",
                "delivery_event", "delivery_receipt");
        assertEquals(8, tableCount);

        Integer migrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM cordys_crm_version WHERE version = ? AND success = 1",
                Integer.class, "1.10.4.1");
        assertEquals(1, migrationCount);

        Integer indexCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics "
                        + "WHERE table_schema = DATABASE() AND index_name IN (?,?,?,?,?,?,?)",
                Integer.class, "uk_org_milestone_revision", "uk_attachment_id", "uk_source_temp_id",
                "idx_org_revision", "uk_org_revision", "idx_org_project_time",
                "uk_org_actor_command_request");
        assertEquals(7, indexCount);
    }

    @Test
    void writesProjectMemberAndMilestoneEventsInBusinessTransaction() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        DeliveryProjectAddResponse project = createProjectAs(adminAuthInfo, customer.getId(), "招新海报");
        TestUser member = createUser("交付-事件成员乙");
        TestUser reviewer = createUser("交付-事件验收人丙");
        for (TestUser user : List.of(member, reviewer)) {
            grant(user, PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        }

        List<DeliveryEvent> events = eventsOf(project.getId());
        assertEquals(1, events.size());
        DeliveryEvent created = events.get(0);
        assertEquals(DeliveryEventAction.PROJECT_CREATED.name(), created.getAction());
        assertEquals(InternalUser.ADMIN.getValue(), created.getActorId());
        assertNull(created.getBeforeState());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), created.getAfterState());
        assertNull(created.getMilestoneId());
        assertNull(created.getRevisionId());
        assertNull(created.getRequestId());
        assertNull(created.getDetail());
        assertEquals(DEFAULT_ORGANIZATION_ID, created.getOrganizationId());
        assertEquals(InternalUser.ADMIN.getValue(), created.getCreateUser());
        assertEquals(InternalUser.ADMIN.getValue(), created.getUpdateUser());
        assertEquals(projectMapper.selectByPrimaryKey(project.getId()).getCreateTime(), created.getCreateTime());

        postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 0,
                List.of(member(member.userId(), DeliveryMemberRole.DELIVERER.name()),
                        member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name()))))
                .andExpect(status().isOk());
        events = eventsOf(project.getId());
        assertEquals(3, events.size());
        List<DeliveryEvent> addedEvents = events.stream()
                .filter(event -> DeliveryEventAction.MEMBER_ADDED.name().equals(event.getAction()))
                .toList();
        assertEquals(2, addedEvents.size());
        assertEquals(Set.of(
                "{\"userId\":\"" + member.userId() + "\",\"role\":\"DELIVERER\"}",
                "{\"userId\":\"" + reviewer.userId() + "\",\"role\":\"REVIEWER\"}"),
                addedEvents.stream().map(DeliveryEvent::getDetail).collect(Collectors.toSet()));
        addedEvents.forEach(event -> {
            assertNull(event.getBeforeState());
            assertNull(event.getAfterState());
            assertNull(event.getMilestoneId());
            assertNull(event.getRequestId());
            assertEquals(InternalUser.ADMIN.getValue(), event.getActorId());
            assertEquals(DEFAULT_ORGANIZATION_ID, event.getOrganizationId());
        });

        postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 1,
                List.of(member(member.userId(), DeliveryMemberRole.REVIEWER.name()),
                        member(reviewer.userId(), DeliveryMemberRole.REVIEWER.name()))))
                .andExpect(status().isOk());
        events = eventsOf(project.getId());
        assertEquals(4, events.size());
        DeliveryEvent roleChanged = events.stream()
                .filter(event -> DeliveryEventAction.MEMBER_ROLE_CHANGED.name().equals(event.getAction()))
                .findFirst().orElseThrow();
        assertEquals("{\"userId\":\"" + member.userId() + "\",\"fromRole\":\"DELIVERER\",\"toRole\":\"REVIEWER\"}",
                roleChanged.getDetail());

        // 失败命令不写事件：过期锁版本与非法里程碑标题均不留下成功事件
        expectError(postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 1, List.of())),
                409, CrmHttpResultCode.CONFLICT, MESSAGE_VERSION_STALE);
        expectError(postAs(adminAuthInfo, "/delivery/milestone/add",
                milestoneAddBody(project.getId(), "   ", "验收标准")),
                400, CrmHttpResultCode.VALIDATE_FAILED, "里程碑标题不能为空");
        assertEquals(4, eventsOf(project.getId()).size());

        MvcResult milestoneResult = postAs(adminAuthInfo, "/delivery/milestone/add",
                milestoneAddBody(project.getId(), "  招新海报 V1  ", "  日期与报名页一致、二维码可读  "))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryMilestoneAddResponse milestone = getResultData(milestoneResult, DeliveryMilestoneAddResponse.class);
        events = eventsOf(project.getId());
        assertEquals(5, events.size());
        DeliveryEvent milestoneCreated = events.stream()
                .filter(event -> DeliveryEventAction.MILESTONE_CREATED.name().equals(event.getAction()))
                .findFirst().orElseThrow();
        assertEquals(milestone.getId(), milestoneCreated.getMilestoneId());
        assertEquals(project.getId(), milestoneCreated.getProjectId());
        assertNull(milestoneCreated.getBeforeState());
        assertEquals(DeliveryMilestoneStatus.OPEN.name(), milestoneCreated.getAfterState());
        assertEquals(InternalUser.ADMIN.getValue(), milestoneCreated.getActorId());
        assertEquals(milestoneMapper.selectByPrimaryKey(milestone.getId()).getCreateTime(),
                milestoneCreated.getCreateTime());

        postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 2, List.of()))
                .andExpect(status().isOk());
        events = eventsOf(project.getId());
        assertEquals(7, events.size());
        List<DeliveryEvent> removedEvents = events.stream()
                .filter(event -> DeliveryEventAction.MEMBER_REMOVED.name().equals(event.getAction()))
                .toList();
        assertEquals(2, removedEvents.size());
        assertEquals(Set.of(
                "{\"userId\":\"" + member.userId() + "\",\"role\":\"REVIEWER\"}",
                "{\"userId\":\"" + reviewer.userId() + "\",\"role\":\"REVIEWER\"}"),
                removedEvents.stream().map(DeliveryEvent::getDetail).collect(Collectors.toSet()));
    }

    @Test
    void addProjectPersistsSessionOwnerAndIsReturnedByPage() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);

        MvcResult created = postAs(adminAuthInfo, ADD, addBody(customer.getId(), "  星河社团-招新海报  "))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryProjectAddResponse data = getResultData(created, DeliveryProjectAddResponse.class);
        projectIds.add(data.getId());

        assertNotNull(data.getId());
        assertEquals(customer.getId(), data.getCustomerId());
        assertEquals("星河社团-招新海报", data.getName());
        assertEquals(InternalUser.ADMIN.getValue(), data.getOwnerId());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), data.getStatus());
        assertEquals(0, data.getLockVersion().intValue());

        DeliveryProject saved = projectMapper.selectByPrimaryKey(data.getId());
        assertNotNull(saved);
        assertEquals(customer.getId(), saved.getCustomerId());
        assertEquals("星河社团-招新海报", saved.getName());
        assertEquals(InternalUser.ADMIN.getValue(), saved.getOwnerId());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), saved.getStatus());
        assertEquals(0, saved.getLockVersion().intValue());
        assertEquals(DEFAULT_ORGANIZATION_ID, saved.getOrganizationId());
        assertEquals(InternalUser.ADMIN.getValue(), saved.getCreateUser());
        assertEquals(InternalUser.ADMIN.getValue(), saved.getUpdateUser());
        assertNotNull(saved.getCreateTime());
        assertEquals(saved.getCreateTime(), saved.getUpdateTime());

        Pager<List<DeliveryProjectListResponse>> pager = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), null, 1, 10))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(1L, pager.getTotal());
        assertEquals(1, pager.getList().size());
        DeliveryProjectListResponse row = pager.getList().get(0);
        assertEquals(data.getId(), row.getId());
        assertEquals("星河社团-招新海报", row.getName());
        assertEquals(InternalUser.ADMIN.getValue(), row.getOwnerId());
        assertNotNull(row.getOwnerName());
        assertFalse(row.getOwnerName().isBlank());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), row.getStatus());
        assertEquals(0L, row.getMilestoneTotal());
        assertEquals(0L, row.getAcceptedCount());
        assertEquals(saved.getUpdateTime(), row.getUpdateTime());
    }

    @Test
    void addProjectValidatesNameBoundariesAndCustomerPresence() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);

        expectError(postAs(adminAuthInfo, ADD, addBody(customer.getId(), "   ")),
                400, CrmHttpResultCode.VALIDATE_FAILED, "项目名称不能为空");
        expectError(postAs(adminAuthInfo, ADD, addBody(customer.getId(), "项".repeat(101))),
                400, CrmHttpResultCode.VALIDATE_FAILED, "项目名称不能超过100个字符");

        Map<String, Object> missingName = new HashMap<>();
        missingName.put("customerId", customer.getId());
        expectError(postAs(adminAuthInfo, ADD, missingName),
                400, CrmHttpResultCode.VALIDATE_FAILED, "项目名称不能为空");

        Map<String, Object> missingCustomer = new HashMap<>();
        missingCustomer.put("name", "招新海报");
        expectError(postAs(adminAuthInfo, ADD, missingCustomer),
                400, CrmHttpResultCode.VALIDATE_FAILED, "客户不能为空");

        String boundaryName = "项".repeat(100);
        MvcResult created = postAs(adminAuthInfo, ADD, addBody(customer.getId(), boundaryName))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryProjectAddResponse data = getResultData(created, DeliveryProjectAddResponse.class);
        projectIds.add(data.getId());
        assertEquals(100, data.getName().length());
        assertEquals(boundaryName, projectMapper.selectByPrimaryKey(data.getId()).getName());

        DeliveryProject example = new DeliveryProject();
        example.setCustomerId(customer.getId());
        assertEquals(1L, projectMapper.countByExample(example));
    }

    @Test
    void addProjectRejectsUnknownCrossOrgPoolAndUnreadableCustomers() throws Exception {
        String unknownCustomerId = IDGenerator.nextStr();
        expectError(postAs(adminAuthInfo, ADD, addBody(unknownCustomerId, "招新海报")),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_INVISIBLE);

        Customer otherOrgCustomer = insertCustomer(InternalUser.ADMIN.getValue(), false,
                "org-other-" + IDGenerator.nextStr());
        expectError(postAs(adminAuthInfo, ADD, addBody(otherOrgCustomer.getId(), "招新海报")),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_INVISIBLE);

        Customer poolCustomer = insertCustomer(InternalUser.ADMIN.getValue(), true, DEFAULT_ORGANIZATION_ID);
        expectError(postAs(adminAuthInfo, ADD, addBody(poolCustomer.getId(), "招新海报")),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_IN_POOL);

        Customer privateCustomer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        TestUser noCustomerRead = createUser("交付-无客户读权限");
        grant(noCustomerRead, PermissionConstants.DELIVERY_ADD);
        expectError(postAs(noCustomerRead.auth(), ADD, addBody(privateCustomer.getId(), "招新海报")),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_INVISIBLE);

        for (Customer customer : List.of(otherOrgCustomer, poolCustomer, privateCustomer)) {
            DeliveryProject example = new DeliveryProject();
            example.setCustomerId(customer.getId());
            assertEquals(0L, projectMapper.countByExample(example));
        }
    }

    @Test
    void addProjectRequiresAddPermissionAndIgnoresClientSuppliedIdentity() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        TestUser creator = createUser("交付-创建人");
        grant(creator, PermissionConstants.CUSTOMER_MANAGEMENT_READ);

        expectError(postAs(creator.auth(), ADD, addBody(customer.getId(), "会话负责人项目")),
                403, CrmHttpResultCode.FORBIDDEN, null);

        grant(creator, PermissionConstants.DELIVERY_ADD);
        Map<String, Object> spoofed = addBody(customer.getId(), "会话负责人项目");
        spoofed.put("ownerId", InternalUser.ADMIN.getValue());
        spoofed.put("organizationId", "org-spoofed");
        spoofed.put("id", "spoofed-project-id");
        MvcResult created = postAs(creator.auth(), ADD, spoofed)
                .andExpect(status().isOk())
                .andReturn();
        DeliveryProjectAddResponse data = getResultData(created, DeliveryProjectAddResponse.class);
        projectIds.add(data.getId());

        assertNotEquals("spoofed-project-id", data.getId());
        assertEquals(creator.userId(), data.getOwnerId());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), data.getStatus());
        DeliveryProject saved = projectMapper.selectByPrimaryKey(data.getId());
        assertEquals(creator.userId(), saved.getOwnerId());
        assertEquals(creator.userId(), saved.getCreateUser());
        assertEquals(creator.userId(), saved.getUpdateUser());
        assertEquals(DEFAULT_ORGANIZATION_ID, saved.getOrganizationId());

        revoke(creator, PermissionConstants.DELIVERY_ADD);
        expectError(postAs(creator.auth(), ADD, addBody(customer.getId(), "重复创建")),
                403, CrmHttpResultCode.FORBIDDEN, null);

        DeliveryProject example = new DeliveryProject();
        example.setCustomerId(customer.getId());
        assertEquals(1L, projectMapper.countByExample(example));
    }

    @Test
    void pageReturnsOnlyVisibleProjectsAndNonMemberGetsEmptyResult() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        DeliveryProjectAddResponse projectA = createProjectAs(adminAuthInfo, customer.getId(), "招新海报");
        DeliveryProjectAddResponse projectB = createProjectAs(adminAuthInfo, customer.getId(), "社团宣传册");

        TestUser member = createUser("交付-成员乙");
        TestUser outsider = createUser("交付-非成员丁");
        grant(member, PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.DELIVERY_READ);
        grant(outsider, PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.DELIVERY_READ);

        MvcResult savedMembers = postAs(adminAuthInfo, MEMBERS, membersBody(projectA.getId(), 0,
                List.of(member(member.userId(), DeliveryMemberRole.DELIVERER.name()))))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryMemberSaveResponse saveResponse = getResultData(savedMembers, DeliveryMemberSaveResponse.class);
        assertEquals(projectA.getId(), saveResponse.getProjectId());
        assertEquals(1, saveResponse.getLockVersion().intValue());
        assertEquals(1, saveResponse.getMembers().size());
        assertEquals(member.userId(), saveResponse.getMembers().get(0).getUserId());
        assertEquals(DeliveryMemberRole.DELIVERER.name(), saveResponse.getMembers().get(0).getRole());

        Pager<List<DeliveryProjectListResponse>> adminPage = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), null, 1, 10))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(2L, adminPage.getTotal());
        assertEquals(Set.of(projectA.getId(), projectB.getId()),
                adminPage.getList().stream().map(DeliveryProjectListResponse::getId).collect(Collectors.toSet()));
        adminPage.getList().forEach(row -> assertFalse(row.getOwnerName().isBlank()));

        MvcResult memberResult = postAs(member.auth(), PAGE, pageBody(customer.getId(), null, 1, 10))
                .andExpect(status().isOk())
                .andReturn();
        Pager<List<DeliveryProjectListResponse>> memberPage = getPageResult(memberResult,
                DeliveryProjectListResponse.class);
        assertEquals(1L, memberPage.getTotal());
        assertEquals(1, memberPage.getList().size());
        DeliveryProjectListResponse memberRow = memberPage.getList().get(0);
        assertEquals(projectA.getId(), memberRow.getId());
        assertEquals("招新海报", memberRow.getName());
        assertEquals(InternalUser.ADMIN.getValue(), memberRow.getOwnerId());
        assertFalse(memberRow.getOwnerName().isBlank());
        assertEquals(DeliveryProjectStatus.ACTIVE.name(), memberRow.getStatus());
        String memberRaw = memberResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertFalse(memberRaw.contains(projectB.getId()));
        assertFalse(memberRaw.contains("社团宣传册"));

        MvcResult outsiderResult = postAs(outsider.auth(), PAGE, pageBody(customer.getId(), null, 1, 10))
                .andExpect(status().isOk())
                .andReturn();
        Pager<List<DeliveryProjectListResponse>> outsiderPage = getPageResult(outsiderResult,
                DeliveryProjectListResponse.class);
        assertEquals(0L, outsiderPage.getTotal());
        assertTrue(outsiderPage.getList().isEmpty());
        String outsiderRaw = outsiderResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertFalse(outsiderRaw.contains(projectA.getId()));
        assertFalse(outsiderRaw.contains(projectB.getId()));
        assertFalse(outsiderRaw.contains("招新海报"));
        assertFalse(outsiderRaw.contains("社团宣传册"));
    }

    @Test
    void pageCountsMilestonesPerProjectAndPaginatesStably() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        DeliveryProjectAddResponse poster = createProjectAs(adminAuthInfo, customer.getId(), "招新海报");
        DeliveryProjectAddResponse posterV2 = createProjectAs(adminAuthInfo, customer.getId(), "招新海报-二版");
        DeliveryProjectAddResponse brochure = createProjectAs(adminAuthInfo, customer.getId(), "社团宣传册");

        insertMilestone(poster.getId(), "初稿", DeliveryMilestoneStatus.OPEN);
        insertMilestone(poster.getId(), "印刷稿", DeliveryMilestoneStatus.ACCEPTED);
        insertMilestone(posterV2.getId(), "修订稿", DeliveryMilestoneStatus.OPEN);

        Pager<List<DeliveryProjectListResponse>> all = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), null, 1, 10))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(3L, all.getTotal());
        Map<String, DeliveryProjectListResponse> byId = all.getList().stream()
                .collect(Collectors.toMap(DeliveryProjectListResponse::getId, Function.identity()));
        assertEquals(2L, byId.get(poster.getId()).getMilestoneTotal());
        assertEquals(1L, byId.get(poster.getId()).getAcceptedCount());
        assertEquals(1L, byId.get(posterV2.getId()).getMilestoneTotal());
        assertEquals(0L, byId.get(posterV2.getId()).getAcceptedCount());
        assertEquals(0L, byId.get(brochure.getId()).getMilestoneTotal());
        assertEquals(0L, byId.get(brochure.getId()).getAcceptedCount());

        Set<String> pagedIds = new HashSet<>();
        Pager<List<DeliveryProjectListResponse>> firstPage = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), null, 1, 2))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(3L, firstPage.getTotal());
        assertEquals(2, firstPage.getList().size());
        firstPage.getList().forEach(row -> pagedIds.add(row.getId()));
        Pager<List<DeliveryProjectListResponse>> secondPage = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), null, 2, 2))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(3L, secondPage.getTotal());
        assertEquals(1, secondPage.getList().size());
        secondPage.getList().forEach(row -> pagedIds.add(row.getId()));
        assertEquals(Set.of(poster.getId(), posterV2.getId(), brochure.getId()), pagedIds);

        Pager<List<DeliveryProjectListResponse>> keywordPage = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), "  招新  ", 1, 10))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(2L, keywordPage.getTotal());
        assertEquals(Set.of(poster.getId(), posterV2.getId()),
                keywordPage.getList().stream().map(DeliveryProjectListResponse::getId).collect(Collectors.toSet()));

        Pager<List<DeliveryProjectListResponse>> singleKeywordPage = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), "宣传册", 1, 10))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(1L, singleKeywordPage.getTotal());
        assertEquals(brochure.getId(), singleKeywordPage.getList().get(0).getId());

        Pager<List<DeliveryProjectListResponse>> emptyKeywordPage = getPageResult(
                postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), "不存在", 1, 10))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(0L, emptyKeywordPage.getTotal());
        assertTrue(emptyKeywordPage.getList().isEmpty());
    }

    @Test
    void pageValidatesInputAndRejectsInvisibleCustomers() throws Exception {
        Map<String, Object> missingCustomer = new HashMap<>();
        missingCustomer.put("current", 1);
        missingCustomer.put("pageSize", 10);
        expectError(postAs(adminAuthInfo, PAGE, missingCustomer),
                400, CrmHttpResultCode.VALIDATE_FAILED, "客户不能为空");

        expectError(postAs(adminAuthInfo, PAGE, pageBody(IDGenerator.nextStr(), null, 1, 10)),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_INVISIBLE);

        Customer otherOrgCustomer = insertCustomer(InternalUser.ADMIN.getValue(), false,
                "org-other-" + IDGenerator.nextStr());
        expectError(postAs(adminAuthInfo, PAGE, pageBody(otherOrgCustomer.getId(), null, 1, 10)),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_INVISIBLE);

        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        expectError(postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), null, 0, 10)),
                400, CrmHttpResultCode.VALIDATE_FAILED, null);
        expectError(postAs(adminAuthInfo, PAGE, pageBody(customer.getId(), null, 1, 0)),
                400, CrmHttpResultCode.VALIDATE_FAILED, null);
    }

    @Test
    void pageRequiresReadPermissionAndReadableCustomer() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        TestUser reader = createUser("交付-仅客户读");
        grant(reader, PermissionConstants.CUSTOMER_MANAGEMENT_READ);

        expectError(postAs(reader.auth(), PAGE, pageBody(customer.getId(), null, 1, 10)),
                403, CrmHttpResultCode.FORBIDDEN, null);

        TestUser deliveryOnly = createUser("交付-仅交付读");
        grant(deliveryOnly, PermissionConstants.DELIVERY_READ);

        expectError(postAs(deliveryOnly.auth(), PAGE, pageBody(customer.getId(), null, 1, 10)),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_INVISIBLE);

        grant(reader, PermissionConstants.DELIVERY_READ);
        Pager<List<DeliveryProjectListResponse>> emptyPage = getPageResult(
                postAs(reader.auth(), PAGE, pageBody(customer.getId(), null, 1, 10))
                        .andExpect(status().isOk())
                        .andReturn(),
                DeliveryProjectListResponse.class);
        assertEquals(0L, emptyPage.getTotal());
        assertTrue(emptyPage.getList().isEmpty());

        revoke(reader, PermissionConstants.DELIVERY_READ);
        expectError(postAs(reader.auth(), PAGE, pageBody(customer.getId(), null, 1, 10)),
                403, CrmHttpResultCode.FORBIDDEN, null);
        revoke(deliveryOnly, PermissionConstants.DELIVERY_READ);
        expectError(postAs(deliveryOnly.auth(), PAGE, pageBody(customer.getId(), null, 1, 10)),
                403, CrmHttpResultCode.FORBIDDEN, null);
    }

    @Test
    void saveMembersEnforcesOwnerVersionAndRosterRules() throws Exception {
        Customer customer = insertCustomer(InternalUser.ADMIN.getValue(), false, DEFAULT_ORGANIZATION_ID);
        DeliveryProjectAddResponse project = createProjectAs(adminAuthInfo, customer.getId(), "招新海报");
        TestUser member = createUser("交付-成员乙");
        TestUser candidate = createUser("交付-候选验收人");
        TestUser outsider = createUser("交付-非成员丁");
        for (TestUser user : List.of(member, candidate, outsider)) {
            grant(user, PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.DELIVERY_READ,
                    PermissionConstants.DELIVERY_UPDATE);
        }

        MvcResult firstSave = postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 0,
                List.of(member(member.userId(), DeliveryMemberRole.DELIVERER.name()))))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryMemberSaveResponse firstResponse = getResultData(firstSave, DeliveryMemberSaveResponse.class);
        assertEquals(1, firstResponse.getLockVersion().intValue());
        assertEquals(1, projectMapper.selectByPrimaryKey(project.getId()).getLockVersion().intValue());
        assertEquals(1, membersOf(project.getId()).size());

        expectError(postAs(member.auth(), MEMBERS, membersBody(project.getId(), 1, List.of())),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_ACTION_FORBIDDEN);
        expectError(postAs(outsider.auth(), MEMBERS, membersBody(project.getId(), 1, List.of())),
                403, CrmHttpResultCode.FORBIDDEN, MESSAGE_INVISIBLE);
        expectError(postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 0, List.of())),
                409, CrmHttpResultCode.CONFLICT, MESSAGE_VERSION_STALE);
        expectError(postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 1,
                        List.of(member(InternalUser.ADMIN.getValue(),
                                DeliveryMemberRole.DELIVERER.name())))),
                400, CrmHttpResultCode.VALIDATE_FAILED, "负责人不能加入成员清单");
        expectError(postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 1,
                        List.of(member(member.userId(), DeliveryMemberRole.DELIVERER.name()),
                                member(member.userId(), DeliveryMemberRole.REVIEWER.name())))),
                400, CrmHttpResultCode.VALIDATE_FAILED, "成员不能重复");
        expectError(postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 1,
                        List.of(member(member.userId(), "OWNER")))),
                400, CrmHttpResultCode.VALIDATE_FAILED, "成员角色不合法");
        expectError(postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 1,
                        List.of(member(IDGenerator.nextStr(), DeliveryMemberRole.DELIVERER.name())))),
                400, CrmHttpResultCode.VALIDATE_FAILED, "成员不属于当前组织");

        assertEquals(1, projectMapper.selectByPrimaryKey(project.getId()).getLockVersion().intValue());
        List<DeliveryMember> unchanged = membersOf(project.getId());
        assertEquals(1, unchanged.size());
        assertEquals(member.userId(), unchanged.get(0).getUserId());
        assertEquals(DeliveryMemberRole.DELIVERER.name(), unchanged.get(0).getRole());

        MvcResult secondSave = postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 1,
                List.of(member(candidate.userId(), DeliveryMemberRole.REVIEWER.name()),
                        member(member.userId(), DeliveryMemberRole.REVIEWER.name()))))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryMemberSaveResponse secondResponse = getResultData(secondSave, DeliveryMemberSaveResponse.class);
        assertEquals(2, secondResponse.getLockVersion().intValue());
        assertEquals(2, secondResponse.getMembers().size());
        assertEquals(Set.of(candidate.userId(), member.userId()),
                secondResponse.getMembers().stream().map(item -> item.getUserId()).collect(Collectors.toSet()));

        DeliveryProject reloaded = projectMapper.selectByPrimaryKey(project.getId());
        assertEquals(2, reloaded.getLockVersion().intValue());
        assertEquals(InternalUser.ADMIN.getValue(), reloaded.getOwnerId());
        Map<String, String> roster = membersOf(project.getId()).stream()
                .collect(Collectors.toMap(DeliveryMember::getUserId, DeliveryMember::getRole));
        assertEquals(2, roster.size());
        assertEquals(DeliveryMemberRole.REVIEWER.name(), roster.get(candidate.userId()));
        assertEquals(DeliveryMemberRole.REVIEWER.name(), roster.get(member.userId()));

        MvcResult clearSave = postAs(adminAuthInfo, MEMBERS, membersBody(project.getId(), 2, List.of()))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryMemberSaveResponse clearResponse = getResultData(clearSave, DeliveryMemberSaveResponse.class);
        assertEquals(3, clearResponse.getLockVersion().intValue());
        assertTrue(clearResponse.getMembers().isEmpty());
        assertTrue(membersOf(project.getId()).isEmpty());
        assertEquals(3, projectMapper.selectByPrimaryKey(project.getId()).getLockVersion().intValue());
    }

    private void expectError(ResultActions actions, int httpStatus, CrmHttpResultCode code, String messageDetail)
            throws Exception {
        ResultActions result = actions.andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code.getCode()));
        if (messageDetail != null) {
            result.andExpect(jsonPath("$.messageDetail").value(messageDetail));
        }
    }

    private ResultActions postAs(AuthInfo auth, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.post(url)
                .header(SessionConstants.HEADER_TOKEN, auth.getSessionId())
                .header(SessionConstants.CSRF_TOKEN, auth.getCsrfToken())
                .header("Organization-Id", DEFAULT_ORGANIZATION_ID)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "zh-CN")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.toJSONString(body));
        return mockMvc.perform(builder).andExpect(content().contentType(MediaType.APPLICATION_JSON));
    }

    private Customer insertCustomer(String owner, boolean inSharedPool, String organizationId) {
        long now = System.currentTimeMillis();
        Customer customer = new Customer();
        customer.setId(IDGenerator.nextStr());
        customer.setName("交付集成测试客户-" + customer.getId());
        customer.setOwner(owner);
        customer.setCollectionTime(now);
        customer.setInSharedPool(inSharedPool);
        customer.setOrganizationId(organizationId);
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

    private DeliveryProjectAddResponse createProjectAs(AuthInfo auth, String customerId, String name)
            throws Exception {
        MvcResult result = postAs(auth, ADD, addBody(customerId, name))
                .andExpect(status().isOk())
                .andReturn();
        DeliveryProjectAddResponse data = getResultData(result, DeliveryProjectAddResponse.class);
        projectIds.add(data.getId());
        return data;
    }

    private void insertMilestone(String projectId, String title, DeliveryMilestoneStatus status) {
        long now = System.currentTimeMillis();
        DeliveryMilestone milestone = new DeliveryMilestone();
        milestone.setId(IDGenerator.nextStr());
        milestone.setProjectId(projectId);
        milestone.setTitle(title);
        milestone.setCriteria("验收标准：" + title);
        milestone.setStatus(status.name());
        milestone.setRevisionNo(0);
        milestone.setLockVersion(0);
        milestone.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        milestone.setCreateTime(now);
        milestone.setUpdateTime(now);
        milestone.setCreateUser(InternalUser.ADMIN.getValue());
        milestone.setUpdateUser(InternalUser.ADMIN.getValue());
        milestoneMapper.insert(milestone);
    }

    private List<DeliveryMember> membersOf(String projectId) {
        DeliveryMember example = new DeliveryMember();
        example.setProjectId(projectId);
        return memberMapper.select(example);
    }

    private List<DeliveryEvent> eventsOf(String projectId) {
        DeliveryEvent example = new DeliveryEvent();
        example.setProjectId(projectId);
        return eventMapper.select(example);
    }

    private TestUser createUser(String name) throws Exception {
        String userId = IDGenerator.nextStr();
        String roleId = IDGenerator.nextStr();
        long now = System.currentTimeMillis();

        Role role = new Role();
        role.setId(roleId);
        role.setName("delivery_it_" + roleId);
        role.setInternal(false);
        role.setDataScope("ALL");
        role.setDescription("delivery integration test role");
        role.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        applyAudit(role, now);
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
        applyAudit(user, now);
        userMapper.insert(user);
        userIds.add(userId);
        roleIdByUserId.put(userId, roleId);

        UserRole userRole = new UserRole();
        userRole.setId(IDGenerator.nextStr());
        userRole.setRoleId(roleId);
        userRole.setUserId(userId);
        applyAudit(userRole, now);
        userRoleMapper.insert(userRole);

        OrganizationUser organizationUser = new OrganizationUser();
        organizationUser.setId(IDGenerator.nextStr());
        organizationUser.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        organizationUser.setDepartmentId("100001");
        organizationUser.setUserId(userId);
        organizationUser.setEnable(true);
        applyAudit(organizationUser, now);
        organizationUserMapper.insert(organizationUser);

        AuthInfo auth = initAuthInfo(userId, DEFAULT_USER_PASSWORD);
        return new TestUser(userId, roleId, auth);
    }

    private void grant(TestUser user, String... permissions) {
        for (String permission : permissions) {
            if (!grantedPermissions.add(user.userId() + ":" + permission)) {
                continue;
            }
            RolePermission rolePermission = new RolePermission();
            rolePermission.setId(IDGenerator.nextStr());
            rolePermission.setRoleId(user.roleId());
            rolePermission.setPermissionId(permission);
            rolePermissionMapper.insert(rolePermission);
        }
        permissionCache.clearCache(user.userId(), DEFAULT_ORGANIZATION_ID);
    }

    private void revoke(TestUser user, String permission) {
        if (!grantedPermissions.remove(user.userId() + ":" + permission)) {
            return;
        }
        RolePermission example = new RolePermission();
        example.setRoleId(user.roleId());
        example.setPermissionId(permission);
        rolePermissionMapper.delete(example);
        permissionCache.clearCache(user.userId(), DEFAULT_ORGANIZATION_ID);
    }

    private void applyAudit(BaseModel model, long now) {
        model.setCreateUser(InternalUser.ADMIN.getValue());
        model.setUpdateUser(InternalUser.ADMIN.getValue());
        model.setCreateTime(now);
        model.setUpdateTime(now);
    }

    private Map<String, Object> addBody(String customerId, String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("customerId", customerId);
        body.put("name", name);
        return body;
    }

    private Map<String, Object> milestoneAddBody(String projectId, String title, String criteria) {
        Map<String, Object> body = new HashMap<>();
        body.put("projectId", projectId);
        body.put("title", title);
        body.put("criteria", criteria);
        return body;
    }

    private Map<String, Object> pageBody(String customerId, String keyword, int current, int pageSize) {
        Map<String, Object> body = new HashMap<>();
        body.put("customerId", customerId);
        if (keyword != null) {
            body.put("keyword", keyword);
        }
        body.put("current", current);
        body.put("pageSize", pageSize);
        return body;
    }

    private Map<String, Object> membersBody(String projectId, int expectedVersion,
            List<Map<String, String>> members) {
        Map<String, Object> body = new HashMap<>();
        body.put("projectId", projectId);
        body.put("expectedVersion", expectedVersion);
        body.put("members", members);
        return body;
    }

    private Map<String, String> member(String userId, String role) {
        Map<String, String> member = new HashMap<>();
        member.put("userId", userId);
        member.put("role", role);
        return member;
    }

    private record TestUser(String userId, String roleId, AuthInfo auth) {
    }
}

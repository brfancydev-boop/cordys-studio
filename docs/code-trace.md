# W02.2 核心代码阅读笔记（代码追踪）

- 追踪基线：`D:/CordysStudio`（HEAD `834ff0f`，上游 CordysCRM 开发副本），只读追踪，未改任何源码。
- 路径简写：`J = backend/crm/src/main/java/cn/cordys`，`W = frontend/packages/web/src`，`F = backend/framework/src/main/java/cn/cordys`。
- 追踪范围按执行手册第 04 节：客户领取、客户详情标签、附件上传下载各一次；每条都标出**权限、事务、文件、SQL** 边界，并给出对交付模块设计的直接结论。
- 说明：行号基于上述提交，后续周次修改代码后会漂移，以方法名与 SQL id 为准。

---

## 1. 客户领取 `POST /pool/account/pick`

### 1.1 请求链路图

```mermaid
sequenceDiagram
    autonumber
    actor U as 浏览器（甲/任意公海成员）
    participant FW as 认证过滤链
    participant C as PoolCustomerController.pick
    participant S as PoolCustomerService.pick
    participant M as MySQL（customer / customer_pool / pick_rule / customer_owner / customer_contact）
    participant TX as CustomerContactService 代理
    participant LOG as LogService @Async
    participant N as CommonNoticeSendService

    U->>FW: POST /pool/account/pick {poolId, customerId}
    Note over FW: 【权限】X-AUTH-TOKEN 会话 + CSRF-TOKEN；Organization-Id → OrganizationContext
    FW->>C: 认证通过，注入 SessionUtils / OrganizationContext
    Note over C: 【权限】@RequiresPermissions(CUSTOMER_MANAGEMENT_POOL:PICK) 仅查角色权限位
    C->>S: checkPoolMember(poolId, userId, orgId)
    S->>M: SELECT customer_pool PK，校验组织；isPoolMember（范围/管理员/含 admin 特例）
    C->>S: pick(request, userId, orgId)
    Note over S: 【事务】类与方法均无 @Transactional，下列步骤各自自动提交
    S->>M: SELECT customer PK + validatePoolResource(组织/池) + isFrozen / unfreezeExpired
    S->>M: SELECT customer_pool PK（取 ownerId 粗判 poolAdmin）
    S->>M: validateCapacity(1, user, org)：用户范围 → 库容查询
    S->>M: SELECT pick_rule WHERE pool_id = ?
    S->>M: 非池管理员：validateDailyPickNum → SELECT customer WHERE owner=? AND in_shared_pool=0 AND collection_time ∈ 今日
    S->>S: ownCustomer(...)
    S->>M: SELECT customer PK 再读；校验组织/池/在池/冻结/限新/前任限制（SELECT customer_owner）
    S->>M: 【SQL】UPDATE customer SET pool_id=NULL, in_shared_pool=false, owner=?, collection_time=?, update_time=? WHERE id=? AND organization_id=? AND pool_id=? AND in_shared_pool IS TRUE AND (frozen IS FALSE OR frozen IS NULL)
    alt 影响行数 = 0
        S->>M: 重新 SELECT customer，做池/冻结校验
        S->>U: 抛出「客户已被占用」(customer.pool.occupied)
    else 影响行数 = 1
        S->>TX: updatePoolContactOwner(customerId, newOwner, recentOwner, orgId)
        Note over TX: 【事务】类级 @Transactional，因 pick 无事务，此次调用单独开启并提交事务
        TX->>M: 【SQL】UPDATE customer_contact cc LEFT JOIN sys_user su ON cc.owner=su.id SET cc.owner=? WHERE (cc.owner=? OR cc.owner='' OR su.id IS NULL) AND customer_id=? AND organization_id=?
        S->>LOG: logService.add(PICK, CUSTOMER_POOL, customer.name)
        Note over LOG: 【事务】@Async 独立线程；不在领取事务内，写 sys_operation_log(+blob)
        S->>N: sendNoticeByConfig(CUSTOMER / CUSTOMER_RECEIVE，仅事件，排除自己)
        Note over N: 同步执行、内部 try/catch 吞异常；不随领取回滚
        S-->>U: 200 / code=100200（无返回体）
    end
```

### 1.2 边界拆解

| 边界 | 实际做法 | 位置 |
| --- | --- | --- |
| 权限 | ① 登录会话 + 组织上下文由过滤器提供；② `@RequiresPermissions` 只校验角色权限位 `CUSTOMER_MANAGEMENT_POOL:PICK`；③ `checkPoolMember` 校验公海存在、同组织、用户属于公海范围或管理员；④ 数据层不按负责人过滤（公海客户无负责人）。 | `PoolCustomerController.pick`、`PoolCustomerService.checkPoolMember / isPoolMember` |
| 事务 | **`PoolCustomerService` 无类级/方法级 `@Transactional`**。客户归属更新是一条自动提交的 UPDATE；联系人改派经代理进入 `CustomerContactService` 的类级事务单独提交；操作日志 `@Async` 在另一线程；通知同步但吞异常。任一步失败都不会回滚已经生效的客户归属。 | `J/crm/customer/service/PoolCustomerService.java:288-304、588-675`；`CustomerContactService.java:123`；`LogService.java:33、add()` |
| 文件 | 无文件读写。 | — |
| SQL | 关键保护在 `ExtCustomerMapper.xml#updateIncludeNullById` 的 WHERE：`id + organization_id + pool_id + in_shared_pool is true + 未冻结`，用**条件更新影响行数**识别竞争；没有 `SELECT ... FOR UPDATE`。日限额是「先 COUNT/SELECT 今日领取数，再更新」，跨行规则无锁。 | `J/crm/customer/mapper/ExtCustomerMapper.xml:809-815`；`validateDailyPickNum`、`validateCapacity` |
| 其它副作用 | 领取成功后**不写** `CustomerOwner` 归属历史（该表由回收、转移、导入等路径写入）；领取只在 `sys_operation_log` 留痕；通知走消息任务配置（默认可能未启用）。 | `CustomerPoolRecycleListener.java:185`；`LogService.add` |

### 1.3 追踪结论与对交付模块的启示

1. **并发保护可借鉴、但不照搬**：上游用「条件 UPDATE + 影响行数复查」而不是行锁，天然防止同一客户被双领；交付模块涉及多表写入（版本、决定、事件、回执），按计划 06 节采用「先锁项目行 → 再读最新状态 → 条件更新 + 唯一索引兜底」。
2. **不要沿用无事务写法**：领取非事务，出现「客户已归属但联系人/日志失败」的部分成功。交付的提交、验收、归档必须单事务；文件复制不在回滚范围，需要单独对账。
3. **不能把上游操作日志当同事务审计**：`LogService.add` 是 `@Async`，无法保证「业务成功 ⇔ 事件存在」。`delivery_event` 必须同步写入并与业务同事务。
4. **管理员特例要显式拒绝**：`isPoolMember` 对 `InternalUser.ADMIN` 直接放行公海；交付项目不继承这种特例——管理员即使有全部权限位，也必须有项目成员资格/角色（负责人、交付成员、验收人）才能读或写，否则 403。
5. **P1 待验证点（本周不改上游）**：`validateDailyPickNum` 先查后改，同一用户并发领取两个不同客户时可能都通过（跨行限额），留给第 8 周 P1 的 C2 实测；同一用户日限额统计把分配所得也计入，是否符合产品预期由 C2 先确认规则。
6. **读权限的多入口不对等**：领取只查功能权限 + 公海成员；客户详情查数据范围 + 协作人；附件按资源回查。交付模块的每个入口都要独立判权，不能因为列表页校验过就跳过详情/历史/附件。

---

## 2. 客户详情标签（客户详情抽屉 → 项目交付标签）

### 2.1 请求链路图

```mermaid
sequenceDiagram
    autonumber
    actor U as 浏览器（甲/乙/丙/丁）
    participant D as customerOverviewDrawer.vue
    participant CFG as GET /account/module/form
    participant GET as GET /account/get/{id}
    participant TAB as CrmTab + useFormDetailTabs
    participant SET as CrmTabSetting
    participant DATA as POST /module/form/detail-tab/customer/{id}/page
    participant ASP as CsPermissionAspect
    participant PERM as ResourcePermissionService
    participant DB as MySQL

    U->>D: 在客户列表点击某客户，打开抽屉
    par 抽屉初始化
        D->>CFG: 拉取客户表单配置（detailTabs、字段）
        Note over CFG: 仅要求登录；返回 FormKey.CUSTOMER 的 ModuleFormConfigDTO（含 detailTabs）
        D->>GET: 拉取客户详情
        Note over GET: 无 @CsPermission；CustomerService.getWithDataPermissionCheck 校验数据范围 / 协作人 / 审批查看
    end
    D->>TAB: staticTabList（10 个内置标签）+ formConfig.detailTabs 合并
    Note over TAB: useFormDetailTabs：按 internalKey 合并展示名与 enable；自定义标签要求 relatedForm + relatedField；enabledDetailTabList 再按 hasAllPermission(tab.permission) 过滤
    D->>D: useFormDetailTabAvailability → 自定义标签可见性（getCustomFormList）
    D->>SET: 读取用户自定义隐藏（settingKey = CUSTOMER-settingKey）→ settingTabList
    SET-->>TAB: displayTabList（用户配置优先，否则 enabledDetailTabList）
    TAB-->>U: 渲染标签栏；无可用标签时 showDetailTabs=false 只剩基础信息
    U->>D: 点击某标签（如「联系人」「商机」或未来的「项目交付」）
    alt 内置独立/静态标签（headRecord / relation / collaborator 等）
        D->>D: v-if activeTab === 'xxx' 渲染专属组件，组件自行调各自接口
    else 关联表单/自定义表单标签
        D->>DATA: 分页请求 {filters, pageNo, pageSize}
        DATA->>ASP: @CsPermission(CUSTOMER_MANAGEMENT:READ, resourceId={#resourceId}, formType=CUSTOMER)
        ASP->>PERM: checkResourcePermission(...)
        Note over PERM: 角色权限位 && 数据范围（客户 ownerId）&& 审批状态；协作人/isolated/关联读补充在 Provider 与 RelatedResourcePermissionService
        PERM->>DB: 读取客户 / 协作人 / 数据范围
        PERM-->>ASP: 通过或抛 403 / 100433
        DATA->>DB: DetailTabDataService 按父资源过滤分页
        DB-->>U: 当前标签数据
    end
```

### 2.2 边界拆解

| 边界 | 实际做法 | 位置 |
| --- | --- | --- |
| 权限 | 标签是否显示是**前端按 `tab.permission` 与表单配置过滤**，只影响体验；真正的数据权限在每个数据接口：客户详情走 service 内的 `getWithDataPermissionCheck`（数据范围 + 协作人 + 审批查看 + 关联读，失败返回 403/`100433`）；详情标签分页用 `@CsPermission` 做「角色权限位 + 数据范围 + 审批状态」；表单配置接口只要求登录。 | `W/views/customer/components/customerOverviewDrawer.vue:534-661`；`W/hooks/useFormDetailTabs.ts`；`J/crm/customer/service/CustomerService.java:425-455`；`J/crm/system/controller/DetailTabDataController.java:45-70`；`CsPermissionAspect`、`ResourcePermissionService.java:90-140、418-460` |
| 事务 | 全部为读接口，无显式事务；`get(id)` 内多次查询（详情 + 字段值 + 表单配置 + 选项 + 字典）未包事务，读到的是各语句各自的快照。 | `CustomerService.get` |
| 文件 | 无（附件字段值只返回附件 ID/元数据，下载另走 `/attachment/*`）。 | — |
| SQL / 配置 | 标签由「代码内置枚举 `InternalDetailTab` + 组织级表单配置 `detailTabs`」共同决定：内置标签按 `internalKey`（枚举名）识别，只能改名/启停，不能删除；独立内置标签的 `relatedFormKey` 与 `relatedFieldInternalKey` 均为空；自定义关联标签依赖 `relatedForm`+`relatedField`，运行时校验关联表单可见性。用户隐藏设置保存在前端设置存储（`CrmTabSetting`）。 | `J/crm/system/constants/InternalDetailTab.java`；`ModuleFormService.resolveDetailTab / getInternalRelatedForms`；`W/components/business/crm-tab-setting` |
| 会话/上下文 | 前端 `displayTabList` 异步就绪前 `detailInitialized=false` 不渲染标签；`initTabList` 在当前 `activeTab` 已被隐藏时回退到第一个标签。 | `customerOverviewDrawer.vue:644-655` |

### 2.3 新增「项目交付」标签的接入结论

1. **复用方式**：在后端 `InternalDetailTab` 增加独立内置标签 `CUSTOMER_DELIVERY(FormKey.CUSTOMER, "module.form.detail_tab.delivery", null, null)`，让表单设计器能配置其名称与启停；在前端 `customerOverviewDrawer.vue` 的 `staticTabList` 增加 `{ name: 'delivery', internalKey: 'CUSTOMER_DELIVERY', permission: ['DELIVERY:READ'], ... }`，并在内容区加 `v-if="activeTab === 'delivery'"` 渲染 `views/customer/components/delivery/index.vue`（自取数）。**不新增一级菜单**。
2. **不放进 `customDetailTabTableList`**：该分支是给「关联表单/自定义表单」复用 `getDetailTabTable` 的通用表格；项目列表有两层状态、操作和独立抽屉，按 `headRecord / collaborator` 这类独立标签的模式实现更清晰。
3. **已有 `detailTabs` 配置的兼容**：新枚举加入后，已有组织的存量 `ModuleForm` 不会自动出现这一项，需要迁移脚本补默认 `detailTabs` 条目（W03.1 处理，或由 `ModuleFormService` 对缺失内置标签做默认补齐并测试）；`CustomerBusinessTabPermissionTest` 等标签测试需同步断言。
4. **权限边界提醒**：`permission: ['DELIVERY:READ']` 只控制标签是否出现在前端；列表接口仍要在 SQL 前限定「当前客户可读 + 当前用户是项目成员」，非成员丁看到标签也只得到空列表与 0 条数（与 W03.3 验收一致）；没有 `DELIVERY:READ` 的用户不显示标签。
5. **切换客户串页风险**：`customerOverviewDrawer` 复用同一实例切换客户时，交付标签组件必须按 `sourceId` 重新请求、先清空旧数据并用请求令牌丢弃过期响应（对应计划 07 节「切客户先清空旧记录」）。

---

## 3. 附件上传与下载

### 3.1 上传临时附件并绑定到客户（W01.3 走通的路径）

```mermaid
sequenceDiagram
    autonumber
    actor U as 浏览器（乙）
    participant AC as AttachmentController
    participant AS as AttachmentService
    participant FS as LOCAL 文件仓库
    participant R as Redis
    participant CU as CustomerController / CustomerService
    participant CFS as CustomerFieldService / BaseResourceFieldService
    participant DB as MySQL（sys_attachment）

    U->>AC: POST /attachment/upload/temp（multipart files）
    Note over AC: 无 @RequiresPermissions；由全局认证过滤器要求已登录
    AC->>AS: uploadTemp(files)
    Note over AS: 要求会话 userId 与组织 orgId 均非空，否则 403
    loop 每个文件
        AS->>FS: 【文件】saveFile → /opt/cordys/data/files/tmp/{tempId}/{原文件名}（LOCAL）
        AS->>R: 【文件】SET attachment:temp:owner:{tempId} = orgId:userId，TTL 1 天
    end
    AS-->>U: tempFileIds[]（此时尚无 sys_attachment 行）
    Note over FS,R: 每天 03:00 TaskCleanupJob → CleanTempResourceListener 清空 tmp 目录（临时文件可能被整目录清掉）
    U->>CU: 保存客户（POST /account/update 或 /add），附件字段值 = [tempId]
    Note over CU: CustomerService 类级 @Transactional；CustomerFieldService 类级 @Transactional（加入同一事务）
    CU->>CFS: syncAttachmentFields → processAttachmentFields
    CFS->>AS: processTemp(orgId, customerId, userId, ids)
    Note over AS: 【事务】自身无 @Transactional，随调用方事务；先校验 ID 格式 / 已转正附件的组织+资源归属 / 新 ID 的 Redis 临时归属
    AS->>FS: 【文件】复制 tmp/{tempId} → /opt/cordys/data/files/{orgId}/pic/{customerId}/{tempId}/（新附件 ID = tempId）
    AS->>DB: INSERT sys_attachment（resource_id=customerId, organization_id, name, size, type...）
    AS->>AS: 与本资源原有附件 diff：不在新清单里的 → 排除审批快照/审批实例引用 → checkPermission → 删除 DB 行与文件目录
    Note over FS: 【文件】文件复制不随数据库回滚：后续 DB 失败时正式目录可能留下孤儿文件
    CU-->>U: 保存成功（ResultHolder）
```

### 3.2 下载与预览

```mermaid
sequenceDiagram
    autonumber
    actor U as 浏览器（成员或丁）
    participant FW as 过滤链
    participant AC as AttachmentController
    participant AS as AttachmentService
    participant DB as MySQL
    participant APS as AttachmentPermissionService
    participant PRV as ResourceAccessContextProvider 列表
    participant RPS as ResourcePermissionService
    participant FS as LOCAL 文件仓库

    alt 下载 GET /attachment/download/{id}
        U->>FW: 带 X-AUTH-TOKEN/Organization-Id 等会话请求头
        FW->>AC: 认证通过
    else 预览 GET /attachment/preview/{id}
        U->>FW: 浏览器/img 标签携带 F_A_TOKEN Cookie（加密 SessionId）
        Note over FW: ShiroFilter 将 /attachment/preview/** 配为 authf（FileAccessAuthFilter）
        FW->>AC: validateToken 校验对应 Session 仍已认证
    end
    AC->>AS: getResource(id)（preview 与 download 共用）
    AS->>AS: checkAttachmentId：正则 [A-Za-z0-9_-]{1,32}
    AS->>DB: SELECT sys_attachment WHERE id = ?
    alt 记录不存在（可能是临时文件）
        AS->>AS: checkTemporaryPermission：Redis 中 orgId:userId 必须等于当前会话（否则 403）
        AS->>FS: 读 tmp/{id}/ 下首个文件
    else 正式附件存在
        AS->>APS: checkReadPermission(attachment)（删除路径用 checkPermission）
        Note over APS: 附件组织必须等于当前 orgId；userId/orgId 非空
        APS->>DB: 审批评论/审批任务/历史经办人特例 + 隔离检查
        APS->>PRV: checkBusinessPermission：遍历 providers，getAccessContext(resourceId, orgId) 非空者负责判定
        alt FormKey.CUSTOMER
            APS->>RPS: 公海：校验公海池读权限 + 公海成员；非公海：checkResourcePermissionWithoutApprovalTask(CUSTOMER_MANAGEMENT:READ, customerId, CUSTOMER)
        else 其它 FormKey
            APS->>RPS: 查对应 READ 权限位 + 数据范围 + 审批状态
        else 无任何 provider 命中（未知/已删除/未来新资源类型）
            APS-->>AS: 403 FORBIDDEN（默认拒绝）
        end
        AS->>FS: 【文件】读 /opt/cordys/data/files/{orgId}/pic/{resourceId}/{attachmentId}/{name}
    end
    AS-->>U: 200 文件流（Content-Disposition、Content-Length、octet-stream/svg）；异常在 try/catch 中记录后返回 null（可能得到空 200）
```

### 3.3 边界拆解

| 边界 | 实际做法 | 位置 |
| --- | --- | --- |
| 权限（上传） | `/attachment/upload/temp` 无权限注解，只要登录即可传；归属由 Redis `attachment:temp:owner:{id} = orgId:userId` 记录，TTL 1 天。 | `AttachmentService.uploadTemp` |
| 权限（绑定） | `processTemp`：已转正附件必须是同组织、同 `resourceId`；新临时文件必须通过 Redis 归属校验（按调用方传入的 `orgId/operatorUserId`，不是会话）；删除清单中的旧附件逐个 `checkPermission`。`appendTemp`：已存在附件校验组织、资源与 `checkPermission`；新文件校验 Redis 归属；新建独立附件 ID，**不删除任何旧附件**。 | `AttachmentService.processTemp:241-330`、`appendTemp:484-545` |
| 权限（读取） | `preview` 与 `download` 共用 `getResource`，**先判权再读文件**；正式附件走 `AttachmentPermissionService.checkReadPermission`，审批参与者特例受隔离校验约束，业务资源按 `ResourceAccessContextProvider` 分派，**未知资源默认 403**；临时文件只允许归属者本人（org:user）读取。 | `AttachmentService.getResource:146-205`；`AttachmentPermissionService.java:82-150` |
| 权限（删除） | `AttachmentController` 只暴露 upload/preview/download，**没有删除接口**；删除只发生在：① `processTemp` 的差集清理；② `deleteForResourceCleanup`（仅供受信任的业务删除调用，绕过权限）；③ `AttachmentService.delete` 走 `checkPermission`。因此交付必须保证：绝不把版本资源 `resourceId` 传给 `processTemp`，也不暴露 `deleteForResourceCleanup`。 | `AttachmentController`；`AttachmentService.delete / deleteForResourceCleanup`；`ApprovalInstanceService:939` |
| 事务 | `AttachmentService` 无类级事务注解，所有 DB 写入随调用方事务（客户保存场景下在 `CustomerService` 类级事务内）；`uploadTemp` 只有文件和 Redis，无事务；文件复制/删除是磁盘操作，**不随数据库回滚**。 | `AttachmentService`（无 `@Transactional`）；`CustomerService.java:163`；`CustomerFieldService.java:15-17` |
| 文件 | 根目录硬编码 `F/file/engine/DefaultRepositoryDir`：默认 `/opt/cordys/data/files`；临时 `…/tmp/{tempId}/`；正式 `…/{orgId}/pic/{resourceId}/{attachmentId}/`。Windows 本机通过目录联接指到 `D:/cordys-studio-data/files`。`uploadTemp` 先落盘再写 Redis，Redis 失败会留孤儿文件；临时目录每天 03:00 被 `TaskCleanupJob` 清空。 | `DefaultRepositoryDir.java`；`TaskCleanupJob.java:29-35`；`CleanTempResourceListener` |
| SQL | `sys_attachment`（`id varchar(32)` 主键、`resource_id`、`organization_id`、`name/size/type/storage`、审计字段），无 `resource_id+organization_id` 显式索引（查询按主键或 resource_id 等值）；正式附件与临时文件共用下载入口靠「主键是否存在」分流。 | `sys_attachment` 建表；`AttachmentService.getResource` |

### 3.4 追踪结论与对交付模块的启示

1. **交付附件绑定复用 `uploadTemp` + `appendTemp`，禁用 `processTemp`**：`processTemp` 是「全量同步 + 差集删除」，对不可覆盖的历史版本资源调用一次就会删掉旧版文件；`appendTemp` 每次生成新附件 ID、只增不删、与调用方共享事务，符合「版本独立附件」。
2. **`appendTemp` 的两个缺口要在交付层补齐**：① 它只对「已存在于目标 `resourceId` 下的附件」复核，新建时只认 Redis 归属——同一个 tempId 在 TTL 内可被重复转存到两个版本，因此需要交付层校验 `source_temp_id` 未被使用（`delivery_revision_file.source_temp_id` 唯一），并拒绝直接传入正式附件 ID；② 返回值只有 ID 列表（按输入顺序一一对应），若要严格建立 tempId → attachmentId 映射，W04 可给 `AttachmentService` 增加返回 `Map<String,String>` 的重载，不改变 `appendTemp` 原行为。
3. **文件格式/大小上游几乎不校验**：全局 multipart 上限 1024MB，交付层必须自行限定首版只收 PDF/PNG、单文件与每版总量上限（见需求 FR-15）。
4. **附件读取权限必须加专用分支**：`AttachmentPermissionService.checkBusinessPermission` 的 provider 列表里没有交付版本，现状会落到「无 provider 命中 → 403」；不能为了放行而新增一个宽泛 provider（`ResourceAccessContextProvider` 同时被列表/导出/变更记录等复用，`FormKey` 枚举也是全局的）。最小改动是在 `checkPermission` 对 `resourceId` 做「是否交付版本」识别（按主键查 `delivery_revision`），命中则调用统一的交付权限服务，按「读取/删除」分别判定：读取要求「当前用户为客户可读 + 项目成员资格」，删除/替换一律拒绝；未命中或客户缺失/不可读时走原有默认拒绝。原有客户、审批、普通附件逻辑不变。
5. **预览与下载认证方式不同**：预览走 Cookie `F_A_TOKEN`（校验会话），下载走常规请求头会话；两者权限判定相同，联调和自动化测试时要分别覆盖（T15 至少覆盖预览与下载各一次）。
6. **回滚与残留**：文件复制先于/独立于数据库事务，事务回滚后 `…/{revisionId}/{attachmentId}/` 可能残留；对账只能按「请求号 + 候选 revisionId 路径」只读核对，不能按目录批量删除（临时目录每日清空、正式目录无自动清理）。

---

## 4. 对交付模块设计的汇总结论

| 结论 | 来源流程 | 落到需求 / 设计 |
| --- | --- | --- |
| 交付写操作必须显式单事务 + 项目行锁，条件更新与唯一索引兜底 | 领取的非事务与条件 UPDATE | FR-34、FR-35、§7.4 并发协议 |
| 成功事件同事务写入 `delivery_event`，不用上游异步日志充当审计 | `LogService.add` 为 `@Async` | FR-40、`docs/reuse-analysis.md` §4 |
| 管理员不自动成为交付角色，权限位 + 客户可读 + 成员资格缺一不可 | `isPoolMember` 的 admin 特例 | FR-26、FR-27 |
| 客户详情标签作为独立内置标签接入，不建一级菜单 | `InternalDetailTab` + `staticTabList` | FR-31、§8 |
| 版本附件用 `uploadTemp` + `appendTemp`，记录 `source_temp_id` 唯一 | `processTemp` 会删旧文件、`appendTemp` 不删 | FR-15、FR-16、§6.3 |
| 附件权限加专用交付分支，未知资源默认拒绝；删除/替换对版本附件恒拒绝 | `AttachmentPermissionService` provider 机制 | FR-29、FR-30 |
| 客户端隐私不泄漏：列表 SQL 前限定成员范围；无权限统一 403 通用文案 | 客户详情多入口权限不一致 | FR-27、§7.2、T02、T15 |
| 客户删除/合并需要在写操作前加「存在交付项目即拒绝」检查 | `CustomerService.checkResourceRef` 仅覆盖删除/批量删除，`merge` 直接 `deleteByIds` | FR-45、§7.5 |

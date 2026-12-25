# W02.3 复用点与模块边界分析（复用点 / 不足 / 备选方案）

- 基线：`D:/CordysStudio`（HEAD `834ff0f`），只读盘点；代码追踪细节见 [code-trace.md](./code-trace.md)，正式需求见 [requirements.md](./requirements.md)。
- 目标：按执行手册 W02.3，盘点现有「项目、审批、附件快照、操作日志」等能力，列出可复用点与不足，确定新增交付模块与审批功能的边界，并记录备选方案与取舍。

## 0. 结论速览

| 能力 | 现状 | 复用方式 | 不足 | 交付模块的做法 |
| --- | --- | --- | --- | --- |
| 项目容器 | **没有** `project` 实体；商机/合同/订单/投标都是表单驱动业务对象 | 不复用表与表单引擎 | 无版本、无不可变附件、无项目角色、无并发验收语义 | 新增 `crm/delivery` 固定表结构模块（`delivery_*` 8 张表） |
| 审批 | 通用审批流引擎（流程/版本/节点/条件/任务/记录/评论/快照/加签/退回），支持会签/或签/依次 | **不复用引擎与表**；借鉴「先锁实例再校验」与 `appendTemp` 模式 | 面向资源字段变更的多节点流程；无「版本绑定、每版一决、首决生效、禁止自验、不可改判」；配置面过重 | 独立 `delivery_decision`；审批模块不改；`/delivery` 不接入审批流 |
| 附件 | 临时上传 + `processTemp`（同步差集）/`appendTemp`（只增）+ 统一权限服务 | 复用 `uploadTemp`、`appendTemp`、`sys_attachment`、下载/预览入口 | `processTemp` 会删旧文件；`appendTemp` 不校验 tempId 复用；无格式/大小上限；未知资源默认 403 | 版本资源 ID = revisionId；新增 `delivery_revision_file`（`source_temp_id` 唯一、sha256）；`AttachmentPermissionService` 加专用分支 |
| 附件/审批快照 | `approval_resource_snapshot`（审批前 JSON 快照）、`approval_instance_attachment` 关联表 | 借鉴「快照 + 引用保护」；不改审批表 | 是字段快照，不是版本级文件快照；审批附件清理逻辑会跳过快照引用 | 验收标准冻结用 `delivery_revision.criteria_snapshot`；版本文件不可删不依赖审批快照 |
| 操作日志/变更记录 | `sys_operation_log(+blob)`、`LogService.add` 为 `@Async`；`ChangeLogService` 只读聚合 | 未来可加 `LogModule.DELIVERY` 做粗粒度后台留痕（可选） | 异步，不在业务事务内；无 `request_id` / 前后状态；不能回答「哪次命令成功」 | 新增 `delivery_event` 同事务写入；`delivery_receipt` 存幂等回执 |
| 权限 | `@RequiresPermissions` 角色权限位、`@CsPermission` 资源级（位+数据范围+审批状态）、`permission.json` + 迁移授权 | 复用常量、注解、数据范围、角色权限存储；新增 `DELIVERY:*` 权限位与默认角色授权脚本 | 管理员在部分入口有特例（如公海 `isPoolMember` 直接放行 admin）；权限位只覆盖模块准入 | 项目角色（负责人/交付成员/验收人）独立于系统权限位；管理员不自动获得项目角色；全部入口在服务层二次判权 |
| 客户详情标签 | `InternalDetailTab` 枚举 + 组织表单配置 `detailTabs` + `CrmTabSetting` 用户隐藏；独立内置标签（关联表单/字段为空） | 复用标签框架，新增独立内置标签 `CUSTOMER_DELIVERY` | 存量组织配置需补齐；前端静态列表 `staticTabList` 在前端硬编码 | 不加一级菜单；前端 `views/customer/components/delivery` 独立取数；切换客户清旧数据 |
| 客户删除/合并 | `CustomerService.delete / batchDelete` 先调 `checkResourceRef`；`merge` 直接 `deleteByIds` 无此校验 | 扩展 `checkResourceRef` + 在 `merge` 写操作前补检查 | 当前仅拦商机/联系人引用；合并路径缺少引用检查 | 任一客户存在交付项目（含已归档）即拒绝删除/合并；不级联删交付历史；转入公海允许但重新判权 |

---

## 1. 现有「项目」能力盘点

- 全仓库无 `project` 表、无 `Project` 实体、无项目路由/Controller；`FormKey` 与左侧菜单只有线索、客户、联系人、跟进、商机、产品/价格/报价、合同、发票、回款、订单、投标、自定义表单等。
- 最接近的容器是商机/合同/订单：它们由 `ModuleForm` + `ModuleField` 动态字段驱动，主表列固定但业务字段在 `*_field` / `*_field_blob`，记录级状态多为 `stage` / 审批 `approvalStatus`，协作方式是 `customer_collaboration` 或 `relatedResourcePermissionService`。
- 这些对象都没有：里程碑、版本号递增、每版一图一决、版本级独立附件、项目成员角色（三种）、归档只读。用自定义表单硬模拟会与「不可覆盖版本、条件更新、唯一决定、附件按版本回查」这些核心约束脱节。

**取舍**：交付模块在 `J/crm/delivery` 新建固定 schema 的模块；复用上游的用户/组织/客户/权限/附件基础设施；不注册成表单驱动模块，也不进审批流配置。

## 2. 审批模块盘点与边界

### 2.1 现有能力（`J/crm/approval`）

- 表/实体：`ApprovalFlow`、`ApprovalFlowVersion`、`ApprovalNode`、`ApprovalNodeApprover`、`ApprovalNodeCondition`、`ApprovalNodeLink`、`ApprovalInstance`、`ApprovalTask`、`ApprovalRecord`、`ApprovalComment`、`ApprovalResourceSnapshot`、`ApprovalInstanceAttachment`、`ApprovalAddSignTask`、`ApprovalReturnBackRecord`。
- 运行机制：业务表单通过 `@HitApproval(formKey, executeType=CREATE/UPDATE/DELETE, ...)` 与 `ApprovalResourceHandler` 挂接；审批实例状态 `NONE/PENDING/APPROVING/APPROVED/UNAPPROVED/REVOKED/AUTO_*`；节点支持会签 `ALL`、或签 `ANY`、依次 `SEQUENTIAL`；动作服务 `ApprovalActionService` 为 `@Transactional(rollbackFor=Exception.class)`，动作方法用 `Isolation.READ_COMMITTED` + `selectByTaskIdForUpdate` **先锁实例再读任务**，避免批量/并发沿用旧快照；附件通过 `AttachmentService.appendTemp` 追加 `ApprovalInstanceAttachment`，与审批共用事务。
- 权限/可见性：`ResourcePermissionService` 在审批期间按 `ApprovalTask` 给待办人临时权限、对提审资源做审批状态校验；变更记录/评论提及有额外只读授权。

### 2.2 与交付验收的语义差异

| 维度 | 审批模块 | 交付内部验收 |
| --- | --- | --- |
| 审批对象 | 业务资源的字段变更/删除，按表单类型配置的流程 | 某个里程碑的某个具体版本（`revision_id`） |
| 流程形态 | 可视化多节点、条件、会签/或签/依次、加签退回 | 固定角色，单步：通过/退回，**首个有效决定生效** |
| 角色来源 | 审批节点配置的审批人/部门/角色/发起人上级 | 项目成员角色（验收人），且禁止提交人自验 |
| 次数/终态 | 一实例可多次流转、驳回后可重提/撤回，支持改判式流转 | 每版 0..1 个决定；写入即事实，**无改判/撤回接口**；旧版决定永久可查 |
| 版本绑定 | 不感知版本，只绑定资源 ID | 决定必须绑定当前待审 `revision_id` + `expectedVersion` |
| 幂等 | 无统一 `request_id` 回执 | 提交/验收按 `request_id` 幂等，回执与业务同事务 |
| 附件 | 审批实例附件（追加，不覆盖） | 版本独立附件（只增、不可删、不可跨版复用） |

### 2.3 边界与备选方案

| 方案 | 做法 | 优点 | 缺点 | 结论 |
| --- | --- | --- | --- | --- |
| A. 复用审批流引擎 | 新表单类型 + 固定单节点「或签」审批流；验收 = 审批通过/驳回 | 少写审批框架、有现成待办/评论/快照 | 需注册新类型、维护流程配置；「首决生效 + 每版一决 + 禁自验 + 不可改判 + 版本/锁版本」都需要绕开或改造引擎；审批状态挂到业务资源上会和客户/附件权限互相牵连；引擎改动影响既有商机/合同/订单审批，回归成本高 | 否决 |
| B. 复用审批表结构另写服务 | 复用 `approval_instance/task/record` 存交付决定 | 表名熟悉 | 语义错配：`instance.type`、节点/轮次字段大多为空；仍需自写防重、幂等、锁；读审批待办/变更记录的地方会误捞交付数据 | 否决 |
| C. **独立 decision 表 + 借鉴审批的并发模式** | 新增 `delivery_decision / delivery_event / delivery_receipt`；事务边界、先锁后读、`READ_COMMITTED`、`appendTemp` 照抄模式不照抄表 | 语义清晰、可独立测试 T11/T12/T13；不触碰上游审批回归 | 需自写防重、锁、错误文案 | **采用** |

**明确边界**：交付模块不触发、不参与上游审批流；交付项目/里程碑不设置审批字段；上游对客户的审批流仍照常影响「客户是否可读」（只读权限校验里的审批状态），交付只把「客户当前可读」当作前置条件重新判定。

## 3. 附件快照与临时上传盘点

- `uploadTemp`：只写磁盘 `…/tmp/{tempId}/` 与 Redis 归属 `attachment:temp:owner:{tempId}=orgId:userId`（TTL 1 天），无 DB 行、无格式/数量/大小校验（全局 multipart 上限 1024MB）；每晚 03:00 `TaskCleanupJob` 清空 tmp 目录。
- `processTemp`：按目标资源全量同步，新增的复制转正、不在清单里的旧附件做差集删除（跳过审批快照/审批实例附件引用，其余逐个 `checkPermission` 后删 DB+目录）。**破坏性**，不能用于历史版本资源。
- `appendTemp`：只增不删，为每个新文件生成独立附件 ID；校验已存在附件属于同组织同资源并通过 `checkPermission`，新文件校验 Redis 归属；返回新附件 ID 列表；DB 插入随调用方事务，文件复制不随事务回滚。**缺口**：tempId 在 TTL 内可重复转存到不同版本（无 `source_temp_id` 唯一约束）；返回列表不直接给出 tempId→attachmentId 映射（按输入顺序可对应，W04 可加返回 Map 的重载）。
- 附件读取：`preview`（Cookie `F_A_TOKEN`）与 `download`（会话头）共用 `getResource`；正式附件走 `AttachmentPermissionService`，审批参与者有特例，业务资源由 `ResourceAccessContextProvider` 分派，未知资源默认 403。**没有交付分支**，改动前交付版本附件会被拒绝——正好符合「默认拒绝」，但不能满足成员读取。
- 快照：`approval_resource_snapshot` 存审批前资源 JSON，被 `processTemp` 用来保护仍被审批引用的附件；它不是版本文件快照。交付的「验收标准冻结」用 `delivery_revision.criteria_snapshot`；版本文件「不可删」不依赖审批快照，而是不提供删除接口 + 附件权限删除分支恒拒绝 + 不调用 `processTemp`。

**取舍**：`sys_attachment.resource_id = revisionId` 复用现有下载/预览/存储路径；新增 `delivery_revision_file`（`revision_id`、`attachment_id` 唯一、`source_temp_id` 唯一、`file_name`、`size`、`sha256`）解决 tempId 复用检测、内容核对与残留对账；W04 在 `AttachmentService` 加返回映射的重载（只增不改原方法）。格式/大小/数量在交付 Service 提交前校验（首版仅 PDF/PNG，≤5 个/版本，单文件 ≤20MB，总计 ≤40MB，比上游更严格）。

## 4. 操作日志与变更记录盘点

- `LogService.add(LogDTO)`：类级 `@Transactional` + 方法 `@Async`，异步执行，不在业务事务内；写 `sys_operation_log` 与 `sys_operation_log_blob`（变更前后 JSON）；`@OperationLog` 注解 + `LogModule` 常量（`framework` 模块），`OperationLogContext` 由切面写入资源名/变更前后值。日志失败不会让业务失败，业务回滚也可能已留下日志。
- `ChangeLogService`：不是独立存储，按表单类型映射到日志模块后查 `sys_operation_log`，只读聚合。
- 交付需要回答「谁、何时、对哪个项目/里程碑/版本做了什么、前后状态、对应哪次 `request_id`」，并要求「成功事件与业务同事务、失败无事件」。上游日志都做不到（异步、无状态迁移、无 requestId），**因此新增 `delivery_event`**；成功事件由 Service 直接 `insert` 在同一事务。可选：归档/建档等粗粒度操作额外用 `@OperationLog` 记一条到上游操作日志便于运维检索（非事实来源，失败不影响业务；需新增 `LogModule.DELIVERY` 常量与文案）。

## 5. 权限、标签与客户侧扩展点

| 复用点 | 位置 | 用法 | 注意 |
| --- | --- | --- | --- |
| 角色权限位定义 | `J/common/constants/PermissionConstants.java` + `resources/permission.json` | 新增权限组「项目交付」：`DELIVERY:READ / ADD / UPDATE / SUBMIT / REVIEW`；迁移脚本给内置角色授权（建议 org_admin 全部、sales_manager 全部、sales_staff 至少 READ+ADD+UPDATE+SUBMIT，REVIEW 按需勾选，W03.1 定稿） | `RoleService.getPermissionDefinitions` 扫描 classpath 下 `permission.json`；权限位只决定模块准入，不代替项目角色 |
| 资源级权限注解 | `@RequiresPermissions`（Shiro 位）、`@CsPermission`（位 + 数据范围 + 审批状态） | 列表/创建用 `@CsPermission(DELIVERY:*, resourceId=customerId, formType=CUSTOMER)` 把客户数据范围纳入；详情/写操作在 Service 内用统一 `DeliveryAccessService` 校验（功能位 + 组织 + 客户可读 + 项目成员角色 + 状态） | 管理员在公海等入口有上游特例，交付一律不做 admin 免成员特例 |
| 客户可读判定 | `ResourcePermissionService.checkResourcePermission(CUSTOMER_MANAGEMENT:READ, customerId, CUSTOMER, ...)`、`RelatedResourcePermissionService.hasRelatedReadPermission`、`CustomerService.getWithDataPermissionCheck` | 父客户可读性作为交付访问前置：客户负责人/协作人/数据范围按上游规则，不复制数据范围 SQL | 客户不可读/已删除/跨组织时项目与附件默认拒绝；删除/合并钩子见下 |
| 客户详情标签 | `InternalDetailTab`（后端）、`customerOverviewDrawer.vue` 的 `staticTabList` / `useFormDetailTabs` / `CrmTabSetting`（前端） | 后端加独立内置标签 `CUSTOMER_DELIVERY`（related 均为 null）；前端加静态标签与内容区分支；存量组织 `detailTabs` 配置由迁移或默认补齐逻辑处理 | 独立标签只能改名/启停不能删；`CustomerBusinessTabPermissionTest` 需更新；不得默认新增一级菜单 |
| 删除/合并客户钩子 | `CustomerService.checkResourceRef(List<String> ids)`（delete、batchDelete 调用）；`CustomerService.merge`（当前未调用） | `checkResourceRef` 增加「存在交付项目即抛 `CUSTOMER_RESOURCE_REF` 类似业务错误并提示」；`merge` 在写操作前对涉及客户做同样检查 | 仅阻止删除/合并；转公海/转交不自动迁移项目，靠重新判权；已归档项目也算「有交付历史」，同样阻止删除 |
| 文件/预览 | `DefaultRepositoryDir`、`AttachmentController`、`AttachmentPermissionService` | 版本附件复用现有上传/下载/预览 URL 与目录规则 | `resourceId = revisionId`，附件分支按主键查 `delivery_revision` 判定，读/删分别判定；未知资源继续默认拒绝 |
| 并发模式 | `ApprovalActionService.lockInstance`（`selectByTaskIdForUpdate` + `READ_COMMITTED`）、领取 `ExtCustomerMapper.updateIncludeNullById` 条件更新 | 交付写操作「项目行 → 里程碑 → 版本/决定」统一加锁顺序；`READ_COMMITTED` 避免等待锁后沿用旧快照；条件更新识别过期页面；唯一索引兜底 | 锁内只做校验、DB 写和受限文件复制，不在锁内等待上传/外部网络；记录锁持有时间 |

## 6. 新增交付模块边界

### 6.1 后端目录（拟议，W03 创建）

```text
J/crm/delivery/
  controller/      DeliveryProjectController、DeliveryMilestoneController、
                   DeliveryRevisionController、DeliveryDecisionController
  service/         DeliveryProjectService、DeliveryMilestoneService、DeliveryRevisionService、
                   DeliveryDecisionService、DeliveryEventService、DeliveryAccessService、
                   DeliveryReceiptService、DeliveryAttachmentService
  domain/          DeliveryProject、DeliveryMember、DeliveryMilestone、DeliveryRevision、
                   DeliveryRevisionFile、DeliveryDecision、DeliveryEvent、DeliveryReceipt
  dto/request|response
  mapper/          ExtDeliveryProjectMapper(.xml) 等（组织过滤、分页、条件写、锁行、回查）
  constants/       DeliveryResultCode、DeliveryConstants（状态/动作/角色/限额/错误键）
```

- 依赖方向保持 `app → crm → framework`；跨模块只通过既有 Service（`AttachmentService`、`ResourcePermissionService`、`CustomerService`、`RelatedResourcePermissionService`、`IDGenerator`、`BaseMapper`）。不新增对 `approval` 的依赖（除复用 `AttachmentService` 外）。
- Controller 只提取会话（`SessionUtils.getUserId()`、`OrganizationContext.getOrganizationId()`）与参数；业务授权、事务、锁、幂等全部在 Service；SQL 放 Mapper XML，列表/总数在 SQL 层限定组织、客户与成员可见范围（`owner_id = :userId OR EXISTS(delivery_member …)`），禁止逐行查成员。
- 迁移：`backend/crm/src/main/resources/migration/<version>/ddl/V<version>_<sequence>__delivery.sql` 与 `dml/...__delivery_permission.sql`；不得修改已发布脚本；当前 `migration/` 最新目录为 `1.10.2`，W03.1 先核对已执行版本与未占用序号。
- 前端：共享 API/类型放 `frontend/packages/lib-shared`（`api/modules/delivery.ts`、`api/requrls/delivery.ts`、`models`、`types`），只导请求与 TS 类型，不引 Web UI；页面组件放 `W/views/customer/components/delivery/`（`index.vue` 列表、`projectDetailDrawer.vue`、`revisionSubmitDrawer.vue`、`decisionDrawer.vue`、`components/...`）；使用 `CrmTab`、`CrmTable`、`useTable`、`CrmDrawer`/`CrmModal` 既有组件与中英文文案。

### 6.2 审批功能的边界结论

- **不改造审批模块**：交付不注册 `FormKey`/`ApprovalResourceHandler`、不调用 `ApprovalActionService`、不新增审批节点类型；审批模块的现有表、接口、前端审批配置不变。
- **不把交付状态写进 `ApprovalStatus`**：客户等资源的 `approvalStatus` 只反映上游审批；交付里程碑状态独立 `delivery_milestone.status`。
- 只有一处「读到」上游审批逻辑：客户是否可读时，上游 `ResourcePermissionService` 会校验客户审批状态，这是交付访问的前置条件之一，交付不绕过。

## 7. 备选方案汇总与取舍记录

| # | 决策点 | 备选 | 取舍理由 |
| --- | --- | --- | --- |
| D1 | 项目载体 | A 自定义表单模块 / B 复用商机或合同 / **C 新建 `crm/delivery` 固定表** | A/B 无版本不可覆盖、无成员角色、无首决语义，动态字段反而增加约束实现成本；选 C |
| D2 | 验收引擎 | A 复用审批流 / B 复用审批表 / **C 独立 decision 表** | 审批是配置化多节点流程，交付是固定单步首决；复用会引入审批权限/待办/快照耦合且需大量特例；选 C，借鉴锁模式 |
| D3 | 附件绑定 | A 复用字段附件 + `processTemp` / **B `appendTemp` + `delivery_revision_file`** / C 自建文件表完全绕开 `sys_attachment` | A 会删旧版文件；C 丢失现有预览/下载/存储/权限基础设施；B 复用存储与入口并补齐 tempId 唯一与哈希 |
| D4 | 附件鉴权 | A 新加 `ResourceAccessContextProvider` + `FormKey` 枚举 / **B `AttachmentPermissionService` 专用交付分支** / C 只靠前端隐藏 | A 会牵动全局枚举与列表/导出多处复用；C 不安全；B 最小改动、未知资源仍默认拒绝、读删分开 |
| D5 | 审计事件 | A 复用 `LogService`(`@Async`) / B 复用变更记录 / **C 新增 `delivery_event` 同事务** | A 异步不保证与业务同成败、无状态与请求号；B 只读聚合日志；选 C，可选叠加 `@OperationLog` 做运维留痕 |
| D6 | 客户详情入口 | A 新增左侧一级菜单 / **B 客户详情独立内置标签** / C 客户表单自定义关联标签 | 计划要求不默认加一级菜单；C 依赖关联表单语义不符；选 B，需枚举 + 磁盘配置兼容 |
| D7 | requestId 幂等 | A 不加，靠前端禁用按钮 / **B 回执表唯一键 + 载荷哈希** / C 分布式锁 | A 无法覆盖超时重发与并发；C 首版明确暂缓分布式锁；选 B，数据库唯一键在单库下可靠 |
| D8 | 并发控制 | A 只依赖唯一索引 / **B 项目行 `FOR UPDATE` + 里程碑条件更新 + 唯一索引兜底** / C Redis 分布式锁 | A 冲突时报错粒度差且难以覆盖归档/成员等组合写；C 非首版范围；选 B |

## 8. 风险与待验证项

1. **临时文件生命周期**：Redis 归属 TTL 1 天 + 每晚 03:00 清空 tmp 目录；跨天未提交的 tempId 会失效。需求中已约定失效临时 ID 拒绝并提示重新上传；测试/演示避免跨 03:00。
2. **文件残留**：`appendTemp` 文件复制在 DB 事务内但不受回滚保护；失败演练（T14）按请求号与候选 `revisionId` 只读核对目录，不能按目录批量删除。
3. **`appendTemp` 返回映射**：当前只返回 ID 列表，W04 视需要加重载返回 `Map<tempId, attachmentId>`；若临时保持原方法，需严格按去重后的输入顺序映射并加单测。
4. **状态冲突的 HTTP 语义**：上游 `RestControllerExceptionHandler` 只对 `CrmHttpResultCode` 按其编码后三位映射 HTTP 状态，其它 `IResultCode`（如 `CustomerResultCode`）统一返回 500。交付需 409（版本过期/状态冲突/请求号复用），建议在 `CrmHttpResultCode` 加法式新增 `CONFLICT(100409)`（及可选 `TOO_MANY_REQUESTS` 不需要），避免改动异常处理主干；资源不可见/无权限统一 403 + `delivery.resource.invisible` 不泄漏存在性。
5. **客户详情存量配置**：已有组织的 `ModuleForm.detailTabs` 是否自动补齐新内置标签需在 W03.1 用真实库升级验证（T01），必要时写 DML 补齐并保留用户既有改名/启停。
6. **管理员特例**：上游多处以 `InternalUser.ADMIN` 或角色权限位放行；交付的 `DeliveryAccessService` 明确不设 admin 免成员分支，测试需覆盖「admin 不在项目成员中也 403」（可归入 T02/T09 补充断言）。
7. **标签/列表切客户串数据**：`customerOverviewDrawer` 实例复用，交付标签组件需按 `sourceId` 重新拉取并丢弃过期响应；慢响应与切换客户纳入 T18 手工走查。
8. **P1 领取回归（不改上游）**：`validateDailyPickNum` 先查后改无锁，同用户并发领取不同客户是否突破日限额留待第 8 周 C2 用真实 MySQL 实验；若确认问题按「先留失败测试再局部修」处理。

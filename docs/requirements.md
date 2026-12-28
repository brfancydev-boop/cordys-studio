# 项目交付模块需求规格（W02.4 正式版）

| 项 | 内容 |
| --- | --- |
| 文档状态 | 正式版（W02.4 产出）；替代 W02.1 初稿，保留其 13 条借鉴规则与 9 条加强规则（附录 A 对照） |
| 适用基线 | 开发副本 `D:/CordysStudio`（上游 CordysCRM，HEAD `834ff0f`） |
| 计划依据 | `cordys-execution-plan/Cordys-12weeks.html` 第 05、06、07、08 节 |
| 相关文档 | [baseline.md](./baseline.md)、[local-setup.md](./local-setup.md)、[code-trace.md](./code-trace.md)（W02.2 代码追踪）、[reuse-analysis.md](./reuse-analysis.md)（W02.3 复用与边界）、[ui-wireframes.html](./ui-wireframes.html)（W02.4 界面草图与走查） |

> **需求来源声明**：没有找到有交付经历的可访谈同学，本样例明确标注为 **个人模拟需求**。需求规则由公开项目「审稿宝 Proofly」（MIT，<https://github.com/liyu-1028/Proofly>，读取其 README、`docs/system-module-list.md`、`docs/database.md`、`docs/mysql-schema.sql`）与设计/软件交付验收的公开行业资料提炼，并结合本手册第 05–08 节的约定改写；只借鉴规则，不复用其代码。走查结论、公开参考链接与个人模拟需求标注同时记录于 `D:/cordys-studio-data/` 的 W02 工作笔记（仓库外，不提交）。

---

## 1. 目标与范围

### 1.1 演示样例（贯穿全程）

- 业务：**青禾摄影工作室**（CordysCRM 内部使用方）为 **星河社团** 制作招新海报。
- 账号与角色：
  - **甲**：交付项目负责人（创建者）。CRM 里先由甲把客户「星河社团」对乙、丙可见（数据范围或协作人）。
  - **乙**：交付成员（提交人）。
  - **丙**：内部验收人（验收人）。
  - **丁**：能查看客户，但**没有加入任何交付项目**。
  - 竞态测试另加一名验收人（丙 2）。
- 验收标准示例：「日期与报名页一致、二维码可读、提交印刷 PDF 和预览 PNG」。
- 主链：客户详情 →「项目交付」标签 → 甲创建项目并配成员/里程碑 → 乙提交错误日期的 V1（PDF+PNG）→ 丙退回并写原因「活动日期应为 9 月 21 日」→ 乙提交 V2 → 丙在旧标签页操作 V1 被拒并提示刷新 → 丙核对 V2 后通过 → 甲归档 → 丁直接访问文件被拒 → 重启应用仍能对照两版文件与决定。
- 只使用自制样例文件与虚构资料。

### 1.2 首版范围（P0）

客户详情内的「项目交付」标签、项目与成员、里程碑与验收标准、不可覆盖的交付版本与独立附件、内部验收（通过/退回）、归档只读、必要审计与事件、幂等与并发控制、权限隔离、错误处理、关键测试与复现文档。

**内部验收，客户本人不登录**；页面、文案与简历统一称「内部验收」。

### 1.3 非目标（P2 暂缓 / 明确不做）

- 客户门户、客户免登录审稿链接、在线点图标注、电子签名、支付、移动端新增页面、自动提醒、多级审批、消息队列、Agent、分布式锁。
- 工作台看板、站内通知、品牌定制、门店多租户、订阅计费、确认单导出 PDF、归档恢复。
- 改稿轮次、变更单、费用与责任判定不进系统（仅保留退回原因与提交说明文本）。
- 首版不提供：删除项目/版本/决定、改判/撤回决定、移交负责人、废弃里程碑、跨项目列表。

---

## 2. 术语与角色

### 2.1 关键概念区分

| 概念 | 说明 |
| --- | --- |
| CRM 客户负责人 | 上游 `customer.owner`，决定客户数据范围；与交付项目负责人**无关**。客户转交不会自动移交项目。 |
| 交付项目负责人（OWNER） | 项目创建者，`delivery_project.owner_id` 唯一来源；创建即绑定，首版不提供转移/移除。 |
| 项目成员角色 | 仅两种：交付成员 `DELIVERER`、验收人 `REVIEWER`；同一用户在同一项目**只有一种角色**；负责人不占成员行。 |
| 系统权限位 | 上游角色权限（新增 `DELIVERY:READ/ADD/UPDATE/SUBMIT/REVIEW`）；只决定模块/动作准入，不代替项目角色。 |
| 内部验收 | 由项目验收人在系统内对具体版本做通过或退回，结果永久绑定该版本；非客户签收。 |

### 2.2 角色能力表

| 角色 | 来源 | 能力概览 |
| --- | --- | --- |
| 负责人甲（OWNER） | 创建项目者，`owner_id` | 配置成员、创建/编辑里程碑（首次提交前）、归档；**无提交权、无验收权**；可读项目、历史、下载（作为成员之一） |
| 交付成员乙（DELIVERER） | 负责人配置 | 提交与重交版本、查看项目/历史/下载；**无配置权、无验收权** |
| 验收人丙（REVIEWER） | 负责人配置 | 对当前待审版本通过/退回、查看项目/历史/下载；**无提交权、无配置权**；禁止验收本人提交的版本 |
| 非成员丁 | 未加入项目 | 可读客户（上游权限），但项目列表为空、总数 0；直接访问项目详情/历史/附件一律被拒 |

> 管理员（如 org_admin）即使拥有全部 `DELIVERY:*` 权限位，**也不会自动获得项目角色**；必须像普通用户一样被加入项目并具备客户可读性。上游在公海等入口对 `InternalUser.ADMIN` 的特例不适用于交付模块。

### 2.3 演示前置条件

1. 甲、乙、丙均具备被授予的 `DELIVERY:*` 权限位（见 §7.2）；丁仅有 `DELIVERY:READ` 与客户读权限（或按环境实际角色）。
2. 甲在 CRM 内把客户「星河社团」对乙、丙可见（数据范围或协作人）；丁本来就可读该客户。
3. 甲创建项目时自动成为负责人；随后通过成员接口加入乙（DELIVERER）、丙（REVIEWER）；`delivery_member` 不允许出现甲。

---

## 3. 需求条目（FR）

> 编号规则：`FR-xx`；每条末尾括号为对应验收用例（T01–T18）。来源对照见附录 A。

### 3.1 项目与成员

- **FR-01 项目创建**：登录用户具备 `DELIVERY:ADD`、当前组织有效、客户存在且同组织、**非公海**、当前用户对客户有读权限时，可创建项目；`owner_id` 固定为会话用户，状态 `ACTIVE`，`lock_version=0`，写入 `PROJECT_CREATED` 事件。不信任请求体中的用户/组织/负责人字段；创建接口**不声称支持重放**（重复点击可能产生两个项目，前端需禁用按钮）。（T02、T10）
- **FR-02 归属关系**：项目只属于一个客户和一个组织；一个客户可有多个项目；跨表读取同时核对组织与父子关系。
- **FR-03 项目角色**：项目只有「负责人 + 交付成员 + 验收人」三种角色；负责人唯一且不在成员表；同一用户同一项目只能有一种成员角色；可配置多名交付成员、多名验收人（竞态测试另加一名验收人）。（T03、T09）
- **FR-04 成员配置**：仅负责人 + `DELIVERY:UPDATE` + 项目 `ACTIVE` 可全量替换成员清单；校验同组织、目标用户当前对客户可读、角色合法、无重复用户、不含负责人（传 `owner_id` 或 `OWNER` 角色一律拒绝）；任一里程碑处于 `IN_REVIEW` 时，替换后必须仍保留至少一名「可用验收人」（定义见 §2/§5.2）；变更写入成员事件；成功时 `project.lock_version + 1`。不存在移除/更换负责人的接口。（T03、T17）
- **FR-05 角色变更与自验**：成员角色变更不修改历史版本的 `submitted_by`/`reviewer_id`；验收时始终比较 `reviewer_id` 与当前版本的 `submitted_by`，相等即拒绝，即使该用户后来被改成验收人也不得通过本人提交的版本。（T09）
- **FR-06 权限叠加原则**：权限矩阵（§4）中的「允许」还需同时满足：① 具备对应 `DELIVERY:*` 权限位；② 同组织；③ 当前客户可读（按上游数据范围、协作人、审批状态规则实时判定）；④ 具备对应项目角色/成员资格；⑤ 业务前置条件（状态、`expectedVersion`、非提交人）。任意一项不满足即拒绝。（T02、T09、T15、T16）
- **FR-07 非成员不可见**：项目列表与总数在 SQL 查询前限定「当前用户是负责人或成员」，非成员（丁）得到 `total=0` 的空列表，不返回任何项目名称、数量、状态；项目详情、里程碑历史、事件时间线对非成员返回 403 通用文案（不泄漏存在性）；跨组织 ID 同样拒绝。（T02、T15）

### 3.2 里程碑与验收标准

- **FR-08 里程碑创建/编辑**：仅负责人 + `DELIVERY:UPDATE` + 项目 `ACTIVE`；编号为 `OPEN`、`revision_no=0`、`lock_version=0`；标题与验收标准均非空（去空白后校验，标准建议至少包含可核对条件，限长 2000）；提交前可编辑（带 `expectedVersion`），提交后冻结。写入里程碑事件。
- **FR-09 首次提交冻结标准**：版本首次提交（`OPEN → IN_REVIEW`）时把当前里程碑标准复制到 `delivery_revision.criteria_snapshot`；此后里程碑的标题与标准不可再修改；后续版本（V2、V3…）的 `criteria_snapshot` 与冻结值一致；不存在修改 `criteria_snapshot` 的接口。（T04、T10）
- **FR-10 里程碑状态机**：仅 `OPEN / IN_REVIEW / CHANGES_REQUESTED / ACCEPTED` 四态，只由提交、退回、通过命令推动（§5）；前端不能直接改状态；非法迁移返回 409 且不产生事件/决定。（T04、T06、T08、T10）
- **FR-11 验收标准与里程碑的已知限制**：首版不提供废弃/取消里程碑，也不提供首次提交后修改标准的接口。验收标准应在首次提交前由负责人确认；若标准本身写错，演示中视为提交前失误处理（先用原标准退回/重交或由负责人在提交前修正）。如后续评审要求可撤销，需新增状态与事件，不在 W02.4 范围内（记为待定 D-3）。

### 3.3 版本与附件

- **FR-12 提交与重交**：仅交付成员（当前用户角色 `DELIVERER`，且非负责人、非验收人）+ `DELIVERY:SUBMIT`；项目 `ACTIVE`；里程碑 `OPEN` 或 `CHANGES_REQUESTED`；请求带 `milestoneId、expectedVersion（里程碑 lock_version）、summary（必填，≤1000）、tempFileIds、requestId`；生成独立 `revision_no = milestone.revision_no + 1`；状态转 `IN_REVIEW`；`current_revision_id` 指向新版本；`milestone.lock_version + 1`；写 `REVISION_SUBMITTED` 事件与回执。（T04、T07、T11、T13）
- **FR-13 版本号与不可覆盖**：`delivery_revision` 以 `(organization_id, milestone_id, revision_no)` 唯一；版本行创建后不更新；新版本不删除、不覆盖旧版本的文件、提交说明、决定与退回原因；每个版本可独立定位与下载。（T04、T07）
- **FR-14 退回后的重交**：`CHANGES_REQUESTED` 下再次提交生成 V2；V1 及其 `REJECT` 决定、原因、文件保持不变；V2 待审；V1 的退回原因可在历史中独立读取；里程碑 `current_revision_id` 在退回时仍指向 V1，重交后指向 V2。（T06、T07）
- **FR-15 附件范围与前置校验**：首版仅接受**本次新上传的临时文件**，格式仅限 PDF、PNG（按扩展名 + 文件头/内容类型复核）；每版本至少 1 个有效文件、最多 5 个；单文件 ≤ 20MB、单版本合计 ≤ 40MB；提交前校验：ID 格式合法、清单去重、临时文件归属当前组织与操作者（Redis 归属且未过期）、**不是已转正附件 ID**、**未被任何历史版本使用过**（`delivery_revision_file.source_temp_id` 唯一）。空附件、重复附件、失效/过期临时 ID、他人临时文件、其他版本正式文件、已用 tempId 全部拒绝，且**无部分成功记录**。（T05）
- **FR-16 版本附件独立与不可变**：通过 `AttachmentService.appendTemp` 为版本转存独立附件 ID；`sys_attachment.resource_id = revisionId`；新增 `delivery_revision_file` 记录 `attachment_id`（唯一）、`source_temp_id`（唯一）、`file_name`、`size`、`sha256`。已提交版本的附件不可修改、删除、替换或重挂到其他版本；不向交付资源调用 `processTemp`，不暴露 `deleteForResourceCleanup`。（T05、T14、T15）
- **FR-17 文件核对与读取**：历史与详情返回每个版本的附件元数据（`attachmentId、fileName、size、sha256`）；下载复用 `GET /attachment/download/{id}`、预览复用 `GET /attachment/preview/{id}`；验收人/成员可下载并核对内容与哈希；无权限者（丁、其他组织、撤销成员、客户不可读）预览与下载均被拒。（T04、T15）

### 3.4 决定（通过 / 退回）

- **FR-18 退回**：仅验收人（`REVIEWER`）+ `DELIVERY:REVIEW` + 项目 `ACTIVE` + 里程碑 `IN_REVIEW` + `revisionId == current_revision_id` + `expectedVersion == milestone.lock_version` + `reviewer != submitted_by`；`reason` 必填（去空白后非空，≤500）；写入唯一 `REJECT` 决定（绑定 `revisionId`）、状态转 `CHANGES_REQUESTED`、`milestone.lock_version + 1`、写 `DECISION_REJECTED` 事件与回执；保留旧文件与旧版本。（T06、T08、T09）
- **FR-19 通过**：条件同 FR-18（`result=APPROVE`，`reason` 可选备注 ≤500）；写入唯一 `APPROVE` 决定、状态转 `ACCEPTED`、`accepted_revision_id = revisionId`、`current_revision_id = revisionId`、`milestone.lock_version + 1`、写 `DECISION_APPROVED` 事件与回执；该里程碑之后不再接受新版本与改判。（T09、T10）
- **FR-20 每版一决与首决生效**：`delivery_decision` 以 `(organization_id, revision_id)` 唯一；一个版本最多一个决定；多名验收人时**首个有效决定生效**；决定写入即事实，不提供修改/撤销/删除接口；后续请求一律失败且不得产生决定或成功事件。（T06、T08、T12）
- **FR-21 旧页面/过期版本拒绝**：对非当前版本、已决定版本、状态不符或 `expectedVersion` 过期的通过/退回请求返回 409，明确区分「版本已更新，请刷新」「里程碑已完成/项目已归档」「页面数据已过期」；不得改变状态、决定、事件；前端引导到最新版本并刷新，**不得自动通过下一版、不得自动重新提交**。（T08、T10）
- **FR-22 决定展示**：详情/历史/抽屉展示当前版本号 Vn、提交人、提交时间、文件、验收标准、退回原因（重交时展示上一版退回原因）；决定展示结果、验收人、时间、原因；操作按钮文案带版本号（如「通过 V2」「退回 V2」）；退回原因必填；处理中禁用重复操作。（T18）

### 3.5 归档与只读

- **FR-23 归档**：仅负责人 + `DELIVERY:UPDATE` + 项目 `ACTIVE` + `expectedVersion == project.lock_version`；至少存在 1 个里程碑且**全部为 `ACCEPTED`**（在项目行锁内再次确认）；设项目 `ARCHIVED`、`project.lock_version + 1`、写 `PROJECT_ARCHIVED` 事件；返回归档状态与时间。（T10、T17）
- **FR-24 归档 ≠ 删除**：归档后项目详情、成员、里程碑、历史、版本、决定、文件仍可读、可下载（授权用户）；不提供删除项目/里程碑/版本/决定接口。（T10）
- **FR-25 归档后只读**：归档后新增/编辑里程碑、成员变更、提交/重交、通过/退回、再次归档全部失败（409 状态冲突，不产生事件/决定/版本/回执）；仍可读与下载。（T10、T17）
- **FR-26 新增需求通道**：已通过内容只读、不覆盖；新需求必须由负责人**新建里程碑**（在项目 `ACTIVE` 时）；归档后不能再加；旧里程碑保持原决定。（T10）

### 3.6 权限与数据隔离

- **FR-27 鉴权来源**：所有接口要求登录；操作人与组织只从服务端会话/上下文（`SessionUtils`、`OrganizationContext`）获取；功能权限位通过 `@RequiresPermissions` / `@CsPermission` 或服务层统一校验；资源级（组织、客户可读、成员资格、角色、状态、非提交人）在服务层每次重新判定；不得只依赖前端按钮或 `allowedActions`。（T02、T09、T15）
- **FR-28 客户变动重判权**：客户转交、转入公海、协作人到期/移除、审批状态导致客户不可读时，旧成员**立即**失去交付访问（含之前拿到的详情/文件 ID 重新请求时仍拒绝）；新客户负责人未被负责人加入项目前也不能查看交付物或附件；项目不自动移交；如原负责人被撤权，首版按计划由 CRM 管理者按既有流程恢复合规访问后再由负责人处理，自动移交暂缓。（T15、T16）
- **FR-29 附件读取授权**：版本附件的预览/下载要求：同组织 + 当前客户可读 + 当前用户是该项目成员（负责人/交付成员/验收人）；丁、其他组织、已撤销成员、客户不可读用户一律 403；权限判定先于文件读取；未知/已删除/缺失客户的附件默认拒绝；临时文件仍只允许归属者本人读取。（T15）
- **FR-30 附件写保护**：普通附件字段保存、替换、删除、审批快照清理等路径不能修改或删除已提交版本附件；交付的专用附件权限分支对「删除/替换」恒拒绝；`deleteForResourceCleanup` 不面向交付开放；`processTemp` 不得作用于任何 `revisionId` 资源。（T15）
- **FR-31 客户详情入口**：客户详情抽屉新增独立内置标签「项目交付」（`InternalDetailTab.CUSTOMER_DELIVERY`），**不新增一级菜单**；标签显示由后端 `detailTabs` 配置（可改名/启停）与前端 `DELIVERY:READ` 共同控制；列表展示项目名、负责人、已通过数/总里程碑数、状态、更新时间；有加载、空态、失败重试；切换客户先清空旧数据并丢弃过期响应。（T18）
- **FR-32 项目详情页**：展示项目名/负责人/状态、成员及角色、各里程碑状态与验收标准、当前版本标记、点击里程碑加载历史（版本、文件、提交人、时间、标准快照、决定与原因）、归档入口；归档前明确提示不可修改；不允许用户通过页面绕过状态限制。（T18）
- **FR-33 提交与内部验收抽屉**：操作前同时展示项目名、验收标准、当前版本号、提交人、文件、退回原因；提交抽屉校验必填项并展示将生成的版本号；验收抽屉（通过/退回）在操作前展示标准+版本+文件+退回原因；按钮带版本号；提交中/处理中禁用；退回原因必填并前端校验；支持键盘提交、长文件名、窄窗口；不把未确认的网络超时显示为「验收失败」。（T18）
- **FR-34 allowedActions 与前端按钮**：详情/列表返回服务端计算的 `allowedActions`（如 `MANAGE_MEMBERS / ADD_MILESTONE / EDIT_MILESTONE / SUBMIT / DECIDE / ARCHIVE`），前端按钮同时受 `allowedActions` 与权限位控制；`allowedActions` 只用于展示，后端仍全量校验；无权限/过期页面点击按钮应得到明确 403/409 而非静默失败。（T09、T15）

### 3.7 幂等、并发、事务与审计

- **FR-35 请求幂等（提交/验收）**：请求必须携带客户端生成的 `requestId`（8–64 位，`[A-Za-z0-9_-]`）；同一用户意图的超时重试沿用原 `requestId`，编辑内容或刷新后做出新操作生成新 `requestId`。`delivery_receipt` 以 `(organization_id, actor_id, command, request_id)` 唯一，保存 `payload_hash` 与 `result_ref`（提交=版本 ID，验收=决定 ID），不保存敏感响应体。处理顺序：**先校验当前权限 → 再查原回执 → 最后检查业务状态**。同键同载荷：权限仍有效则返回原结果引用（不重复写版本/决定/事件），权限已失效（被移出项目、角色变更失去命令权限、客户不可读）则 403 不回放；同键异载荷：409 请求号复用；同一 `requestId` 被并发提交时，唯一键冲突后回滚，开新事务重查回执再返回或拒绝。（T13）
- **FR-36 并发与锁序**：所有交付写命令遵循统一锁序：**项目行 → 里程碑 → 版本/决定**；事务隔离级别使用 `READ_COMMITTED`（或经真实 MySQL 验证的等价方案），在事务内先锁后读，避免沿用事务外旧快照；条件更新必须带组织、主键、状态、当前版本、`lock_version` 等条件且影响行数必须为 1，否则回滚返回 409；唯一索引兜底：版本序号、每版唯一决定、成员唯一、回执唯一、`source_temp_id` 唯一；事务内失败全部回滚（含事件与回执）。（T11、T12、T17）
- **FR-37 提交竞态**：两个不同 `requestId` 同时提交同一里程碑的相同 `lock_version`，只有一个版本落库、一个成功事件、一个回执；另一方收到 409（版本/状态冲突），其临时文件不得绑定到任何版本；数据库中不存在半成品版本或孤儿正式附件记录。（T11）
- **FR-38 验收竞态**：两名有效验收人分别以不同 `requestId` 对同一版本一个通过、一个退回（或都通过），只有一行决定、一条成功事件，最终状态与胜出请求一致；败方 409；失败方不残留回执/事件/文件变化。（T12）
- **FR-39 三种编号**：`revision_no` 为业务版本号 V1/V2；`lock_version` 为并发标记（里程碑每次提交/退回/通过 +1，项目在成员变更/归档时 +1）；`request_id` 为一次用户意图标识。示例：首次提交后 V1 / 里程碑锁版本 1；退回后仍是 V1 / 锁版本 2；再次提交后 V2 / 锁版本 3；通过后 V2 / 锁版本 4。客户端提交与验收都带当前 `lock_version` 作为 `expectedVersion`。（T04、T06、T07、T08）
- **FR-40 事件与时间线**：项目创建、成员变更、里程碑创建/编辑、提交、退回、通过、归档均写入 `delivery_event`（组织、项目、里程碑、版本、操作人、动作、前后状态、`request_id`、时间、必要 detail），**成功事件与业务写同事务提交**，失败回滚不得留下成功事件；操作日志不依赖 Redis 或上游异步日志；时间线可回答「谁、何时、对哪个项目/里程碑/版本、做了什么、结果如何」。（T18）
- **FR-41 事务边界与附件补偿**：数据库写失败全回滚；文件复制不受数据库回滚保护，残留处理只能「只读对账」：记录请求号与候选 `revisionId`/附件路径，核对无有效引用且超过保留期后按既有清理机制处理，**禁止按目录批量删除**；锁内只做校验、数据库写与受限文件复制（单版本 ≤ 40MB、≤ 5 个文件），不等待用户上传、不调用外部网络；记录锁持有时间。（T14）
- **FR-42 错误与响应**：沿用仓库 `ResultHolder` 响应封装与国际化文案；错误分层见 §7.3（参数错误 400/100400；未登录 401/100401；无权限/资源不可见 403/100403 且不泄漏存在性；状态冲突 409/100409；请求号复用 409/101409；临时故障 500/100500 可重试）。前端区分「确定失败」与「结果待确认」：超时/5xx 显示「结果待确认」并提供「查询当前结果 / 按原请求重试」；不得静默替换版本号或自动再次提交。（T08、T13、T18）

### 3.8 客户侧与兼容性

- **FR-43 客户删除/合并/转公海策略**：删除或合并客户前检查是否存在交付项目（含已归档，视为有交付历史）：存在则拒绝并明确提示（扩展 `CustomerService.checkResourceRef`，并在 `CustomerService.merge` 写操作前补同样检查）；首版**不级联删除**交付历史；转入公海允许但触发重新判权（FR-28）；若客户缺失或不可读，其关联项目与附件默认拒绝访问；不支持的批量/审批后删除场景记录验证结果于 T16 与 `docs/verification.md`。（T16）
- **FR-44 升级与兼容**：空库安装与原版样例库升级均成功；原客户、普通附件、原有标签与权限行为不被破坏；新增迁移文件不改已发布脚本，迁移序号在 W03.1 核对后取未占用值；新增内置标签兼容存量组织 `detailTabs` 配置（缺失时默认展示或由迁移补齐，保留既有改名/启停与用户隐藏设置）。（T01、T18）
- **FR-45 测试与文档**：T01–T18 预期见 §9；实际结果、命令、报告与已知限制在 W09 写入 `docs/verification.md`；业务逻辑尽量后端自动化覆盖，界面按仓库约定手工走查；**不得靠修改数据库推进业务流程**；并发用例用独立连接/线程/屏障、真实 MySQL 验证，按计划第 08 节执行多轮并逐轮清理（轮数为实验计划，不推导「零风险」）。

---

## 4. 角色权限矩阵

前置条件（矩阵中的「允许」全部需要满足，见 FR-06）：① 对应 `DELIVERY:*` 功能权限位；② 当前组织为项目所属组织；③ 当前客户可读（数据范围/协作人/审批状态）；④ 具备对应项目角色/成员资格；⑤ 业务状态、`expectedVersion`、禁止自验等约束。

| 操作 | 负责人甲（OWNER） | 交付成员乙（DELIVERER） | 验收人丙（REVIEWER） | 非成员丁 |
| --- | --- | --- | --- | --- |
| 查看客户详情「项目交付」标签 | 允许（有 `DELIVERY:READ` 且客户可读） | 允许 | 允许 | 标签可见（若有 `DELIVERY:READ`），但列表空、`total=0` |
| 项目详情、版本、历史、时间线、下载 | 允许 | 允许 | 允许 | 拒绝（403 通用文案） |
| 创建项目 | 允许（`DELIVERY:ADD` + 客户可读，成为该项目的负责人） | 同左（按权限位） | 同左（按权限位） | 若具备权限位且客户可读也可创建成为负责人；否则拒绝 |
| 配置成员和里程碑、归档 | 允许 | 拒绝 | 拒绝 | 拒绝 |
| 提交与重交 | 拒绝 | 允许 | 拒绝 | 拒绝 |
| 通过或退回 | 拒绝 | 拒绝 | 允许，**禁止自验**（`reviewer != submitted_by`） | 拒绝 |
| 修改或删除已提交版本/决定 | 拒绝 | 拒绝 | 拒绝 | 拒绝 |
| 修改或删除已提交版本附件 | 拒绝 | 拒绝 | 拒绝 | 拒绝 |

补充：
- 项目成员表只允许 `DELIVERER` / `REVIEWER`；负责人不能被加入成员表、不能被移除或改角色；无负责人转移接口。
- 验收人可对任意里程碑的当前待审版本验收（不要求其提交过该里程碑）；同一项目可有多个验收人，首个有效决定生效。
- 管理员不自动替代交付角色；撤销成员后，其旧会话/旧页面发起的任何新写请求均失败（T17）。

---

## 5. 状态机与编号

### 5.1 状态图

```mermaid
stateDiagram-v2
    direction LR
    state "项目 ACTIVE" as PA
    state "项目 ARCHIVED" as PX
    [*] --> PA: POST /project/add（创建者=负责人）
    PA --> PX: POST /project/archive（负责人；≥1 里程碑且全部 ACCEPTED）
    PX --> [*]

    state "里程碑 OPEN（无版本，可编辑标准）" as MO
    state "里程碑 IN_REVIEW（当前 Vn 待审）" as MR
    state "里程碑 CHANGES_REQUESTED（Vn 被退回）" as MC
    state "里程碑 ACCEPTED（Vn 通过，只读）" as MA
    [*] --> MO: POST /milestone/add（负责人）
    MO --> MR: POST /revision/submit（交付成员；生成 V1；首次提交冻结标准；lock+1）
    MC --> MR: POST /revision/submit（交付成员；生成 V(n+1)；lock+1）
    MR --> MC: POST /decision/add REJECT（验收人，原因必填，非提交人；lock+1）
    MR --> MA: POST /decision/add APPROVE（验收人，非提交人；lock+1）
    MA --> [*]
```

### 5.2 状态迁移表

| 当前状态 | 动作及条件 | 执行后 | 写入事件 | 失败返回 |
| --- | --- | --- | --- | --- |
| （无项目） | 有 `DELIVERY:ADD`、同组织、客户可读且非公海、名称合法 | 项目 `ACTIVE`，`owner_id=会话用户`，`lock_version=0` | `PROJECT_CREATED` | 400/403 |
| 项目 `ACTIVE`，里程碑 `OPEN` | 负责人写标题、验收标准；提交前可编辑（带 `expectedVersion`），标准非空 | 里程碑保持 `OPEN`（`lock_version` 按编辑 +1） | `MILESTONE_CREATED` / `MILESTONE_UPDATED` | 400/403/409 |
| 项目 `ACTIVE`，里程碑 `OPEN` 或 `CHANGES_REQUESTED` | 交付成员提交说明 + ≥1 有效文件 + `requestId` + `expectedVersion`；`OPEN` 首次提交要求标准非空；需至少一名交付人与一名**可用验收人**（`REVIEWER` 角色 + 同组织 + 当前客户可读 + 非该版本提交人） | 生成独立 `revision_no+1` 的 Vn；`IN_REVIEW`；`current_revision_id=Vn`；`lock_version+1`；首次提交写入 `criteria_snapshot` 并冻结标题/标准 | `REVISION_SUBMITTED` | 400/403/409 |
| 项目 `ACTIVE`，里程碑 `IN_REVIEW` | 验收人对当前 Vn 退回必填原因、非提交人、`expectedVersion` 匹配 | 写 `REJECT` 决定；`CHANGES_REQUESTED`；`current_revision_id` 仍为 Vn；`lock_version+1`；Vn 及其文件不可修改 | `DECISION_REJECTED` | 400/403/409 |
| 项目 `ACTIVE`，里程碑 `IN_REVIEW` | 验收人对当前 Vn 通过、非提交人、`expectedVersion` 匹配 | 写 `APPROVE` 决定；`ACCEPTED`；`accepted_revision_id=current_revision_id=Vn`；`lock_version+1` | `DECISION_APPROVED` | 400/403/409 |
| 项目 `ACTIVE`，里程碑 `ACCEPTED` | 新增需求：负责人新建里程碑；已通过里程碑只读，不覆盖原决定 | 新里程碑 `OPEN`；原里程碑不变 | `MILESTONE_CREATED` | 409 |
| 项目 `ACTIVE` | 负责人归档：≥1 个里程碑且全部 `ACCEPTED`、`expectedVersion` 匹配、锁内复检 | 项目 `ARCHIVED`；`project.lock_version+1`；所有业务写操作关闭，授权用户仍可查阅/下载 | `PROJECT_ARCHIVED` | 403/409 |
| 项目 `ARCHIVED` | 任何写操作（建/改里程碑、成员、提交、决定、归档） | 一律失败，不产生事件/决定/版本/回执 | — | 409 `delivery.conflict.project_closed` |
| 项目 `ACTIVE` | 成员全量替换：负责人 + `expectedVersion` 匹配；目标用户同组织且客户可读；不含负责人；无重复用户；有待审里程碑时保留 ≥1 可用验收人 | 更新成员集合；`project.lock_version+1` | `MEMBER_ADDED` / `MEMBER_REMOVED` / `MEMBER_ROLE_CHANGED` | 400/403/409 |

> 「待审时保留至少一位可验收人」与「提交时需存在可用验收人」分别由成员接口与提交接口校验；若可用验收人因客户可见性变化而暂不可用，提交/验收请求在权限判定阶段失败，不会产生半成品。

### 5.3 三种编号

| 编号 | 含义 | 规则 |
| --- | --- | --- |
| `revision_no` | 对外展示的业务版本号 V1、V2… | 里程碑内递增；`OPEN` 时为 0；首次提交为 1；`(organization_id, milestone_id, revision_no)` 唯一 |
| `lock_version` | 并发标记 / 过期页面识别 | 里程碑：每次提交、退回、通过 +1；项目：成员替换、归档等项目级配置写 +1；起始 0；请求携带 `expectedVersion`；条件更新必须匹配 |
| `request_id` | 一次用户意图的幂等标识 | 客户端生成（8–64 位 `[A-Za-z0-9_-]`）；同内容超时重试沿用；编辑内容/刷新后新操作重新生成；仅对提交与验收保存回执 |

示例：首次提交后为 V1 / 里程碑锁版本 1；退回后仍是 V1 / 锁版本 2；再次提交后为 V2 / 锁版本 3；通过后为 V2 / 锁版本 4。项目行锁独立于里程碑锁：任何交付写命令都先锁项目行，再操作里程碑。

---

## 6. 数据模型（拟议）

### 6.1 表清单（新增 `delivery_*` 8 张表）

通用约定（沿用上游 MySQL 表）：`id VARCHAR(32) PK`；`organization_id VARCHAR(32) NOT NULL`；时间 `BIGINT` 毫秒时间戳；字符集 `utf8mb4`、`utf8mb4_general_ci`；`ENGINE=InnoDB`；主键/组织/外键列类型与现有表一致；逻辑外键不建物理 FK（与上游一致），跨表读取必须同时核对 `organization_id` 与父子关系。审计字段沿用 `create_time/create_user/update_time/update_user`（不可变表可只保留 `create_time/create_user` 或专用时间字段）。所有 ID 由 `IDGenerator.nextStr()` 生成。

| 表 | 关键字段（省略通用组织、ID 与审计字段） | 约束 / 索引 |
| --- | --- | --- |
| `delivery_project` | `customer_id`, `name`, `owner_id`, `status(ACTIVE/ARCHIVED)`, `lock_version INT DEFAULT 0` | `idx_org_customer(organization_id, customer_id, update_time, id)`；`idx_org_owner(organization_id, owner_id)`；`owner_id` 为负责人唯一来源 |
| `delivery_member` | `project_id`, `user_id`, `role(DELIVERER/REVIEWER)` | `uk_org_project_user(organization_id, project_id, user_id)`（最左前缀已覆盖按组织+项目查询，未再建 `idx_org_project`）；不存负责人；同一用户仅一行（服务层拒绝 `user_id = owner_id`） |
| `delivery_milestone` | `project_id`, `title`, `criteria`, `status(OPEN/IN_REVIEW/CHANGES_REQUESTED/ACCEPTED)`, `current_revision_id`, `accepted_revision_id`, `revision_no INT DEFAULT 0`, `lock_version INT DEFAULT 0` | `idx_org_project_status(organization_id, project_id, status)`（最左前缀已覆盖按组织+项目查询，未再建 `idx_org_project`）；初始序号/锁版本为 0 |
| `delivery_revision` | `milestone_id`, `revision_no`, `summary`, `criteria_snapshot`, `submitted_by`, `submitted_at` | `uk_org_milestone_revision(organization_id, milestone_id, revision_no)`（最左前缀已覆盖按组织+里程碑查询，未再建 `idx_org_milestone`）；提交后不更新、复用的旧资源 ID 不重挂 |
| `delivery_revision_file` | `revision_id`, `attachment_id`, `source_temp_id`, `file_name`, `size`, `sha256 CHAR(64)` | `uk_attachment_id(attachment_id)`；`uk_source_temp_id(source_temp_id)`；`idx_org_revision(organization_id, revision_id)`；`attachment_id` 对应 `sys_attachment.id`（该行 `resource_id=revision_id`、`organization_id` 相同）；`source_temp_id` 防止临时文件跨版本/跨资源复用 |
| `delivery_decision` | `revision_id`, `result(APPROVE/REJECT)`, `reason`, `reviewer_id`, `decided_at` | `uk_org_revision(organization_id, revision_id)`（**每版最多一个决定**）；`REJECT` 时 `reason` 非空（服务层 + 可选 CHECK）；不提供改判接口 |
| `delivery_event` | `project_id`, `milestone_id`, `revision_id`, `actor_id`, `action`, `before_state`, `after_state`, `request_id`, `detail` | `idx_org_project_time(organization_id, project_id, create_time, id)`；成功事件与业务同事务；`action` 取值见 §6.3 |
| `delivery_receipt` | `actor_id`, `command(SUBMIT_REVISION/ADD_DECISION)`, `request_id`, `payload_hash CHAR(64)`, `result_ref`, `create_time` | `uk_org_actor_command_request(organization_id, actor_id, command, request_id)`；只保存提交/验收成功回执与结果引用，不保存敏感响应 |

> `delivery_revision` 的 `criteria_snapshot` 为首次提交冻结标准的快照；后续版本沿用同一冻结值。`delivery_revision_file.sha256` 用于内容核对与残留/重复提交对账（T04、T05、T14）。

### 6.2 关系

```mermaid
erDiagram
    CUSTOMER ||--o{ DELIVERY_PROJECT : "1 对多"
    DELIVERY_PROJECT ||--o{ DELIVERY_MEMBER : "成员（与 owner 分离）"
    DELIVERY_PROJECT ||--o{ DELIVERY_MILESTONE : "1 对多"
    DELIVERY_MILESTONE ||--o{ DELIVERY_REVISION : "1 对多（V1..Vn）"
    DELIVERY_REVISION ||--o{ DELIVERY_REVISION_FILE : "独立附件"
    DELIVERY_REVISION ||--o| DELIVERY_DECISION : "0 或 1 个决定"
    DELIVERY_PROJECT ||--o{ DELIVERY_EVENT : "时间线"
    DELIVERY_PROJECT ||--o{ DELIVERY_RECEIPT : "scope: actor+command+requestId"
```

- 项目 1 对多成员/里程碑/事件；里程碑 1 对多版本；版本 1 对 0..1 决定、1 对多附件文件；事件可关联项目、里程碑、版本；回执按组织+操作者+命令+请求号唯一。
- 附件行 `sys_attachment.resource_id = revision_id`，通过 `delivery_revision_file` 与版本建立一对一映射；不把版本附件挂到客户或里程碑资源上。

### 6.3 事件动作（`delivery_event.action`）

`PROJECT_CREATED`、`MEMBER_ADDED`、`MEMBER_REMOVED`、`MEMBER_ROLE_CHANGED`、`MILESTONE_CREATED`、`MILESTONE_UPDATED`、`REVISION_SUBMITTED`、`DECISION_REJECTED`、`DECISION_APPROVED`、`PROJECT_ARCHIVED`。`detail` 可存 JSON 摘要（如成员变更前后角色、退回原因不重复存则可不存；以事实表为准）；`before_state/after_state` 记录项目或里程碑状态。

### 6.4 迁移与代码位置

- 迁移目录：`backend/crm/src/main/resources/migration/<version>/ddl/V<version>_<sequence>__delivery.sql` 与 `dml/...__delivery_permission.sql`。当前 `migration/` 最新版本目录为 `1.10.2`（`1.10.0/1.10.1/1.10.2` 已有文件）；W03.1 **先核对 `cordys_crm_version` 与目录，取未占用序号**，不改已发布脚本。
- 权限定义：`resources/permission.json` 增加「项目交付」组与 `DELIVERY:READ / ADD / UPDATE / SUBMIT / REVIEW`；迁移脚本写入内置角色默认授权（建议：`org_admin`、`sales_manager` 全部；`sales_staff` 至少 `READ/ADD/UPDATE/SUBMIT`，`REVIEW` 按演示需要授予；自定义角色由管理员勾选）。权限位只做模块准入，最终仍需项目角色。
- 后端包：`J/crm/delivery/{controller,service,dto,domain,mapper,constants}`（见 [reuse-analysis.md](./reuse-analysis.md) §6.1）。
- 客户删除/合并钩子：`CustomerService.checkResourceRef` 增加「存在交付项目 → 抛业务错误并提示」；`CustomerService.merge` 在写操作前对涉及客户做同样检查；不级联删除交付数据。

---

## 7. 接口草案

### 7.1 通用约定

- 统一前缀 `/delivery`；JSON 请求/响应；沿用 `ResultHolder` 封装：成功 `{"code":100200,"message":"...","data":{...}}`，失败 `{"code":<业务码>,"message":"...","messageDetail":...}`。
- 认证：与 Web 端一致携带 `X-AUTH-TOKEN`、`CSRF-TOKEN`、`Organization-Id`；操作人与组织由服务端会话/上下文取得，请求体不得携带并被信任的 `userId/organizationId`。
- 所有 ID 为字符串（上游 `VARCHAR(32)`）；时间为毫秒时间戳；`expectedVersion` 为对应聚合的 `lock_version` 整数。
- 分页沿用仓库 `BasePageRequest` 的 `current`、`pageSize`（W03.2 落地时对齐，草案中的 `pageNo` 不再使用）；响应为 `PageUtils` 的 `{current, pageSize, total, list}`。
- 权限注解：列表/创建使用 `@CsPermission` 将客户数据范围纳入；其余接口在 Controller 标注 `@RequiresPermissions(DELIVERY:*)` 并由 `DeliveryAccessService` 统一做资源级校验（组织、客户可读、成员资格、角色、状态、非提交人）。
- 不可见资源统一返回 403 `delivery.resource.invisible`（不泄漏存在性）；已是成员但动作不允许返回 403 `delivery.action.forbidden`（可说明角色/自验原因）；可见项目下的子资源不存在返回 404 `delivery.not_found`。

### 7.2 接口清单

| # | 方法与路径 | 主要输入 | 权限/角色 | 返回或校验 | 幂等/锁 |
| --- | --- | --- | --- | --- | --- |
| 1 | `POST /delivery/project/page` | `customerId`、`keyword?`、`current`、`pageSize` | `DELIVERY:READ` + 客户可读；SQL 限定成员范围 | `{total, rows:[{id, name, ownerId, ownerName, status, milestoneTotal, acceptedCount, updateTime}]}`；稳定排序（`update_time desc, id desc`）；不逐行查成员（负责人名批量取，计数子查询/聚合） | 只读 |
| 2 | `POST /delivery/project/add` | `customerId`、`name` | `DELIVERY:ADD` + 同组织客户可读且非公海 | `{id, customerId, name, ownerId, status:"ACTIVE", lockVersion:0}`；负责人=会话用户；写 `PROJECT_CREATED`；不声称支持重放 | 无项目行锁；重复点击可能建两个项目（前端禁用） |
| 3 | `GET /delivery/project/get/{id}` | 项目 ID | `DELIVERY:READ` + 成员（任一角色）+ 客户可读 | `{id, customerId, name, ownerId, ownerName, status, lockVersion, members:[{userId,userName,role}], milestones:[{id,title,criteria,status,currentRevisionId,acceptedRevisionId,revisionNo,lockVersion,allowedActions}], allowedActions:{...}}`；`allowedActions` 由服务端按当前用户与状态计算，前端仅展示 | 只读 |
| 4 | `POST /delivery/project/members` | `projectId`、`expectedVersion`、`members:[{userId, role}]` | `DELIVERY:UPDATE` + 负责人 + `ACTIVE` | 校验同组织、客户可读、无重复用户、不含负责人、待审时保留 ≥1 可用验收人；返回 `{projectId, lockVersion, members:[...]}`；写成员事件 | 锁项目行 → 校验 `expectedVersion` → 替换成员 → `project.lock_version+1` |
| 5 | `POST /delivery/milestone/add` | `projectId`、`title`、`criteria` | `DELIVERY:UPDATE` + 负责人 + `ACTIVE` | 返回 `{id, projectId, title, criteria, status:"OPEN", revisionNo:0, lockVersion:0}`；写 `MILESTONE_CREATED` | 锁项目行 → 插入 |
| 6 | `POST /delivery/milestone/update` | `milestoneId`、`expectedVersion`、`title`、`criteria` | `DELIVERY:UPDATE` + 负责人 + `ACTIVE` | 仅 `OPEN` 且 `revisionNo=0`；标准非空；返回 `{id, title, criteria, status, revisionNo, lockVersion}`；写 `MILESTONE_UPDATED` | 锁项目行 → 条件更新（状态/版本） |
| 7 | `POST /delivery/revision/submit` | `milestoneId`、`expectedVersion`、`summary`、`tempFileIds`、`requestId` | `DELIVERY:SUBMIT` + `DELIVERER` | 生成 V(n+1)、`IN_REVIEW`、独立附件、`delivery_revision_file`、事件、回执；返回 `{revisionId, milestoneId, revisionNo, status:"IN_REVIEW", lockVersion, submittedAt, files:[{attachmentId,fileName,size,sha256}]}`；同键同载荷回放 `{revisionId, milestoneId, revisionNo, submittedAt, replayed:true}` | 锁项目行 → 权限 → 回执 → 状态/条件更新 → appendTemp → 事件/回执（详见 §7.4） |
| 8 | `GET /delivery/milestone/history/{id}` | 里程碑 ID | `DELIVERY:READ` + 成员 + 客户可读 | `{milestone:{...}, revisions:[{revisionId, revisionNo, summary, submittedBy, submittedByName, submittedAt, criteriaSnapshot, files:[{attachmentId,fileName,size,sha256}], decision:{id,result,reason,reviewerId,reviewerName,decidedAt}|null}], events:[...]}`；`revisions` 按 `revision_no` 升序 | 只读 |
| 9 | `POST /delivery/decision/add` | `milestoneId`、`revisionId`、`expectedVersion`、`result(APPROVE/REJECT)`、`reason?`、`requestId` | `DELIVERY:REVIEW` + `REVIEWER` + 非提交人 | `REJECT` 原因必填；校验当前版本与锁版本；写唯一决定、状态、事件、回执；返回 `{decisionId, milestoneId, revisionId, result, status:"ACCEPTED"/"CHANGES_REQUESTED", lockVersion, decidedAt}`；回放 `{decisionId, milestoneId, revisionId, result, decidedAt, replayed:true}` | 锁项目行 → 权限 → 回执 → 状态/条件更新 → 决定/事件/回执 |
| 10 | `POST /delivery/project/archive` | `projectId`、`expectedVersion` | `DELIVERY:UPDATE` + 负责人 + `ACTIVE` | ≥1 里程碑且全部 `ACCEPTED`；返回 `{projectId, status:"ARCHIVED", lockVersion, archivedAt}`；写 `PROJECT_ARCHIVED` | 锁项目行 → 锁内复检全部通过 → 条件更新 |
| 11 | `GET /delivery/project/events/{id}` | 项目 ID、`limit?` | `DELIVERY:READ` + 成员 + 客户可读 | 项目时间线 `[{id, action, actorId, actorName, milestoneId, revisionId, beforeState, afterState, createTime, detail?}]`；按时间倒序 | 只读（补充接口，供项目详情时间线） |

> 说明：`POST /revision/submit` 中 `summary` 为提交说明（必填）；`POST /decision/add` 中 `APPROVE` 的 `reason` 作为可选备注，`REJECT` 必填。`allowedActions` 仅表达当前用户可见动作（如 `MANAGE_MEMBERS/ADD_MILESTONE/EDIT_MILESTONE/SUBMIT/DECIDE/ARCHIVE`），每个写接口仍重新校验全部条件。

### 7.3 错误分层与文案

| 场景 | HTTP | 业务码 | 国际化键（示例） | 前端处理 |
| --- | --- | --- | --- | --- |
| 参数错误（缺字段、长度、非法 `result`、非空 `reason` 缺失、文件格式/数量/大小、`requestId` 格式） | 400 | 100400（`CrmHttpResultCode.VALIDATE_FAILED`） | `delivery.param.invalid`、`delivery.reason.required`、`delivery.file.invalid`、`delivery.request_id.invalid` | 表单内提示，保持输入；不自动重试 |
| 未登录 / 会话失效 | 401 | 100401（`UNAUTHORIZED`） | 上游默认 | 跳登录 |
| 非成员、跨组织、客户不可读、项目/版本/附件不可见或不存在 | 403 | 100403（`FORBIDDEN`） | `delivery.resource.invisible`（"资源不存在或无权访问"） | 通用无权限提示，不泄漏资源是否存在；列表为空 `total=0` |
| 是成员但动作不允许（角色不足、负责人不能提交、交付成员不能验收、自验、非负责人归档/配成员） | 403 | 100403（`FORBIDDEN`） | `delivery.action.forbidden`、`delivery.self_review.forbidden` | 明确说明原因；不显示成功态 |
| 状态冲突（版本已更新/非当前版本/里程碑已完成/项目已归档/页面 `expectedVersion` 过期） | 409 | 100409（新增 `CrmHttpResultCode.CONFLICT`） | `delivery.conflict.revision_changed`、`delivery.conflict.milestone_closed`、`delivery.conflict.project_closed`、`delivery.conflict.version_stale` | 提示并给「刷新」入口；刷新后重新读取最新状态；**禁止自动通过下一版、禁止自动重提交** |
| 请求号复用（同键异载荷） | 409 | 101409（新增 `CrmHttpResultCode.REQUEST_CONFLICT`，末三位 409 映射为 HTTP 409） | `delivery.request.reused`（"请求号已用于其他内容，请刷新后重试"） | 刷新并生成新 `requestId`；不自动换号重放 |
| 临时故障（复制失败、事件写入失败、锁等待超时、数据库瞬时错误） | 500 | 100500（`FAILED`） | `delivery.temporary_failure`（"操作未完成，请按原请求重试"） | 显示「结果待确认」，提供「查询当前结果 / 按原请求重试」（沿用原 `requestId`）；不显示为「验收失败」 |
| 可见项目下的子资源不存在（如项目可见但里程碑 ID 不属于该项目） | 404 | 100404（`NOT_FOUND`） | `delivery.not_found` | 提示资源不存在并刷新详情 |

> 实现提示（复用分析 §8.4）：`RestControllerExceptionHandler` 只对 `CrmHttpResultCode` 按 `code % 1000` 映射 HTTP 状态；`101409 % 1000 = 409`，因此新增两个枚举值即可复用现有处理器，不需要改异常处理主干。若 W05 实现时希望用模块级 `DeliveryResultCode`，必须另加显式映射分支，不采用。

### 7.4 提交与验收的事务/幂等协议

**请求号与载荷哈希**：
- `requestId`：客户端每次用户意图生成一个（UUID/随机串，8–64 位）；响应丢失或网络超时重试沿用原值；修改内容、刷新后重新决策生成新值。
- 规范化载荷：按固定顺序拼接 `command`、`projectId`、`milestoneId`、`revisionId`、`expectedVersion`、`result`、`normalizedReason`（去首尾空白、`\r\n` 归一为 `\n`）、`tempFileIds`（去重后排序、逗号连接），做 SHA-256 存 `payload_hash`。端点/项目/里程碑/版本/动作/理由/文件任一变化都会得到不同哈希 → 同键异参 409。
- 回放只返回不可变事实：提交回放 `revisionId/revisionNo/submittedAt/replayed=true`；验收回放 `decisionId/result/decidedAt/replayed=true`；不承诺当前状态仍与首次响应相同（客户端需要时重新查询）。

**提交 `POST /revision/submit` 步骤**：
1. **锁前校验**（不改变业务状态）：参数与 `requestId` 格式；`tempFileIds` 非空、≤5、去重后数量一致；逐项检查组织+操作者的 Redis 临时归属、临时目录存在、扩展名/内容为 PDF/PNG、单文件大小与总量；检查 `source_temp_id` 未被 `delivery_revision_file` 使用、不是已转正附件 ID；计算文件元数据/SHA-256。失败直接 400/403，不进入事务。
2. **开启事务（READ_COMMITTED，rollbackFor=Exception）**：按 `milestoneId` 查出 `projectId`（组织过滤）；`SELECT … FOR UPDATE` 锁定 `delivery_project` 行（按组织+项目主键）。
3. **重新校验权限**：项目存在且同组织；客户当前可读；操作人是项目 `DELIVERER`（且不是负责人；负责人不占成员行）；否则 403。
4. **查回执（在状态校验之前）**：按组织+操作者+`SUBMIT_REVISION`+`requestId` 查 `delivery_receipt`；命中且 `payload_hash` 相同 → 返回回放（事务内只读提交）；命中且哈希不同 → 409/101409；未命中继续。
5. **校验状态**：重新读取并锁定/校验里程碑：项目 `ACTIVE`；里程碑 `OPEN` 或 `CHANGES_REQUESTED`；`expectedVersion == milestone.lock_version`；否则 409（版本已更新/页面过期/项目已归档）。首次提交（`revision_no=0`）校验标准非空；校验至少一名交付人与一名**可用验收人**。
6. **生成版本与文件**：`newRevisionId = IDGenerator.nextStr()`；`newRevisionNo = revision_no + 1`；`criteriaSnapshot = milestone.criteria`（首次提交写入后即冻结）。先做条件更新：
   `UPDATE delivery_milestone SET status='IN_REVIEW', current_revision_id=?, revision_no=?, lock_version=lock_version+1, update_time=? WHERE id=? AND organization_id=? AND project_id=? AND status IN ('OPEN','CHANGES_REQUESTED') AND lock_version=? AND revision_no=?`
   影响行数 ≠ 1 → 抛冲突回滚。插入 `delivery_revision`；调用 `AttachmentService.appendTemp`（按输入顺序返回附件 ID）复制并插入 `sys_attachment`（`resource_id=newRevisionId`）；插入 `delivery_revision_file`（记录 `attachment_id/source_temp_id/file_name/size/sha256`）。
7. **写事件/回执并提交**：插入 `REVISION_SUBMITTED` 事件（`before/after`、`request_id`）与 `delivery_receipt`（`command=SUBMIT_REVISION`、`payload_hash`、`result_ref=newRevisionId`）。任一步失败整体回滚；记录 `requestId`、`milestoneId`、候选 `newRevisionId`（用于文件残留只读对账）。
8. **同键并发撞唯一键**：若提交时因 `delivery_receipt` 唯一键冲突失败，回滚后在**新事务**重查回执：命中同哈希 → 返回回放；否则 409/101409。不在已失败事务内继续写。

**验收 `POST /decision/add` 步骤**（以两人同时验收为例）：
1. 参数校验（`result` 枚举、`REJECT` 时原因必填、`requestId` 格式）；锁前不读业务状态。
2. 开启事务：由 `milestoneId` 得 `projectId`，`SELECT … FOR UPDATE` 锁项目行；重新读取成员、客户可读性、里程碑、版本、决定。
3. **权限**：操作人必须是项目 `REVIEWER` 且客户可读；`reviewer != revision.submitted_by`（自验一律 403）；负责人/交付成员 403。
4. **回执**：查 `delivery_receipt`（组织+操作者+`ADD_DECISION`+`requestId`）；命中同哈希 → 返回回放；命中异哈希 → 409/101409。
5. **状态**：项目 `ACTIVE`；里程碑 `IN_REVIEW`；`current_revision_id == revisionId`；`revisionId` 属于该里程碑；`expectedVersion == milestone.lock_version`；否则 409（区分版本已更新/里程碑已结束/项目已归档）。若该版本已有决定（唯一索引/查询）→ 409。
6. **条件更新**：`APPROVE`：`UPDATE delivery_milestone SET status='ACCEPTED', accepted_revision_id=?, lock_version=lock_version+1, update_time=? WHERE id=? AND organization_id=? AND project_id=? AND status='IN_REVIEW' AND current_revision_id=? AND lock_version=? AND accepted_revision_id IS NULL`；`REJECT`：`SET status='CHANGES_REQUESTED', lock_version=lock_version+1, … WHERE … status='IN_REVIEW' AND current_revision_id=? AND lock_version=?`（`current_revision_id` 不变，`accepted_revision_id` 保持 NULL）。影响行数必须为 1，否则回滚 409。
7. **写事实**：插入唯一 `delivery_decision`（`uk_org_revision` 兜底）；插入 `DECISION_REJECTED/APPROVED` 事件；插入 `delivery_receipt`（`result_ref=decisionId`）；提交事务。
8. 失败回滚：页面遇到 409 重新读取；**严禁自动把决定提交到 V2**；网络超时显示「结果待确认」，按原 `requestId` 重试或查询当前状态。

**归档与成员变更**：同样「锁项目行 → 重读 → 权限/回执（成员/归档无 requestId 回执）→ `expectedVersion` 校验 → 条件更新 → 事件 → 提交」。归档与新建里程碑并发时，两者都先锁项目行：归档先成功则新建看到 `ARCHIVED` 失败；新建先成功则归档在锁内看到存在未通过项而失败（FR-23、T17）。

### 7.5 客户删除/合并校验点

- `CustomerService.deleteWithApprovalCheck` / `delete` / `batchDelete` 已有 `checkResourceRef(ids)`，在其中增加「交付项目存在性检查」：`SELECT 1 FROM delivery_project WHERE organization_id=? AND customer_id IN (…) LIMIT 1`，存在则抛出与 `CUSTOMER_RESOURCE_REF` 同类的业务错误并提示「客户存在交付项目历史，不能删除」。
- `CustomerService.merge` 当前未调用 `checkResourceRef` 且直接 `deleteByIds` 被合并客户：在写操作前对 `mergeIds`（及涉及客户）执行同样检查；存在交付项目则拒绝合并并提示；目标客户保留交付项目但负责人/可见性变化后按 FR-28 重新判权。
- 转入公海（`toPool`）允许，不阻塞；但客户进入公海后旧负责人不可读，交付访问立即被拒；P1/C 系列不要求改公海领取逻辑。
- 以上扩展点与测试断言记录于 T16；若后续发现审批通过后的删除路径绕过 `checkResourceRef`，在 `deleteCustomerResource` 前补一次检查（W03/W07 验证）。

---

## 8. 页面与交互

### 8.1 界面清单

| 界面 | 位置 | 必须显示 | 关键交互 |
| --- | --- | --- | --- |
| 客户详情 →「项目交付」标签 | `W/views/customer/components/customerOverviewDrawer.vue` 新增静态标签 + `W/views/customer/components/delivery/index.vue` | 项目名、负责人、已通过数/总里程碑数、状态（进行中/已归档）、更新时间、空态/加载/失败重试、「新建项目」按钮（有权限时） | 复用 `CrmTab`、`CrmTable`、`useTable`；点击项目打开项目详情抽屉；切客户先清空旧记录并丢弃过期响应；不新增一级菜单 |
| 新建/编辑项目与里程碑 | `delivery/components/projectFormDrawer.vue`、`milestoneFormDrawer.vue` | 客户名（只读）、项目名、成员选择（交付成员/验收人分组）、里程碑标题与验收标准 | 成员保存带 `expectedVersion`；提交前可编辑标准，首次提交后编辑入口消失/禁用（提示「已冻结」） |
| 项目详情抽屉 | `delivery/projectDetailDrawer.vue` | 项目名、负责人、状态、成员与角色、里程碑列表及状态、验收标准、当前版本标记、归档入口、时间线入口 | 点击里程碑再加载历史（避免全量）；归档前明确提示「归档后不可修改，新增需求请新建里程碑」；按 `allowedActions` 显示按钮 |
| 提交抽屉（乙） | `delivery/revisionSubmitDrawer.vue` | 里程碑标题、冻结的验收标准、将生成的版本号、说明输入、文件选择（PDF/PNG，上限提示）、上次退回原因（若有） | 上传走 `/attachment/upload/temp`；提交中禁用；提交携带 `requestId`（同一意图重试复用）；成功/超时态区分 |
| 内部验收抽屉（丙） | `delivery/decisionDrawer.vue` | 项目名、里程碑标题、验收标准、当前版本号 Vn、提交人/时间、文件列表与预览/下载、本版提交说明、上一版退回原因 | 操作前展示全部上下文；按钮文案带版本号（通过 V2 / 退回 V2）；退回原因必填；处理中禁用；过期提示刷新 |
| 超时/过期/冲突态 | 上述抽屉内 | 「结果待确认」或「版本已更新，请刷新」，显示刷新入口 | 先查当前结果或按原请求重试；**禁止静默替换版本号、自动通过下一版、自动重新提交** |

### 8.2 文案与交互约束

- 按钮文案带版本号（如「通过 V2」「退回 V2」）；提交说明与退回原因中英双语文案键；空数据文案区分「暂无交付项目」；长文件名截断并保留 tooltip；窄窗口下抽屉内容可滚动。
- 所有页面展示的 `allowedActions`、权限位、按钮状态只是体验层；后端全量校验并返回明确错误码/文案。
- 前端请求超时或 5xx：显示「结果待确认」；保留原 `requestId` 供重试；重试前可先调用详情/历史接口查询该版本/决定是否已产生；查不到再按原请求重试。
- 过期页面（其他验收人已处理或乙已提交 V2）：收到 409 后刷新项目详情/历史，定位到最新版本，不自动重试原决定。

### 8.3 角色走查（逐条对照演示样例）

| 步骤 | 操作人 | 操作与输入 | 预期（页面/接口） | 对应用例 |
| --- | --- | --- | --- | --- |
| 1 | 甲 | 在 CRM 为客户「星河社团」配置乙、丙可见；打开客户详情 | 甲可读客户；丁也可看客户；甲看到「项目交付」标签，空态提示暂无项目 | T02 |
| 2 | 甲 | 在「项目交付」标签新建项目「星河社团-招新海报」 | 成功；项目状态 ACTIVE；甲为负责人；刷新/重启后仍在；`PROJECT_CREATED` 事件 | T02、T10 |
| 3 | 甲 | 加入乙为交付成员、丙为验收人，保存 | 保存成功；`project.lock_version` 增加；成员事件记录；尝试把甲自己加入成员被拒 | T03 |
| 4 | 甲 | 新建里程碑「招新海报定稿」，填写验收标准「日期与报名页一致、二维码可读、提交印刷 PDF 和预览 PNG」 | 里程碑 OPEN、V0、锁 0；提交前可再编辑标准 | T04 |
| 5 | 乙 | 打开项目详情 → 提交版本：填写说明，上传错误日期（例如 9 月 20 日）的 PDF + PNG 各一份 | 成功生成 V1；状态 IN_REVIEW；里程碑锁 1；标准快照冻结；甲/丙/乙均可下载并核对内容与 sha256；甲不能再改标准 | T04 |
| 6 | 丁 | 打开同一客户详情，尝试找项目；直接请求项目详情/历史/附件 ID | 标签内无项目、`total=0`，无名称与数量泄漏；直接请求项目/文件均 403；客户详情与普通附件正常 | T02、T15 |
| 7 | 丙 | 在验收抽屉对 V1 选「退回」，理由留空提交；再填写「活动日期应为 9 月 21 日，请更新 PDF 和预览图」提交 | 空理由被拒（400/必填提示）；填写后成功：V1 唯一 REJECT 决定、状态 CHANGES_REQUESTED、锁 2；V1 文件与提交说明保留 | T06 |
| 8 | 丙 | 再次对 V1 点通过（旧页面/重复记录） | 409 版本/状态冲突并提示刷新；不产生新决定、不产生成功事件；最终仍为 CHANGES_REQUESTED | T08 |
| 9 | 乙 | 打开被退回的里程碑，看到退回原因；提交 V2（修正日期 PDF+PNG，新说明，新 `requestId`） | 生成 V2（状态 IN_REVIEW、锁 3）；V1 与 V2 的 revisionId/文件互不覆盖；V1 的退回原因仍独立可读；V2 待审 | T07 |
| 10 | 丙 | 在打开很久的旧标签页对 V1 点「通过 V1」 | 409，提示「版本已更新，请刷新」；不改变 V2 待审状态；决定/事件数不变 | T08 |
| 11 | 丙 | 刷新后在抽屉中核对 V2 的标准、版本号、文件、提交人，点「通过 V2」 | 成功：V2 唯一 APPROVE 决定、状态 ACCEPTED、`accepted_revision_id=V2`、锁 4；V1 的 REJECT 仍在历史 | T10 |
| 12 | 甲 | 对未全部通过的场景点归档（另备一个 OPEN 里程碑） | 被拒（409/400 文案：存在未通过里程碑）；补齐并通过后才可归档 | T10 |
| 13 | 甲 | 点击归档，确认提示后提交 | 成功：项目 ARCHIVED；归档后尝试新增里程碑、改成员、重交、再归档均 409；历史/文件仍可读可下载 | T10、T17 |
| 14 | 丁 | 直接访问 V2 文件的预览/下载 URL | 403；普通客户附件访问不受影响 | T15 |
| 15 | 丙/乙 | 在 V2 通过后尝试对 V2 再退回或再通过（新 `requestId`） | 409（里程碑已 ACCEPTED）；不出现第二个决定或成功事件 | T10、T12 |
| 16 | 甲（管理员视角） | 构造管理员账号未加入该项目，尝试查看项目/文件 | 即使管理员有全部权限位，仍 403（不自动获得交付角色） | T09 补充 |
| 17 | 甲 | 模拟客户转交/协作人到期/转入公海后再访问 | 旧成员立即无法读取项目与文件（重新请求 403）；新客户负责人未加入前不可查（列表空、直接访问 403） | T16 |
| 18 | 所有人 | 重启后端/前端后重新登录，复查 V1/V2 文件、决定、事件、归档状态 | 数据与文件持久化可对照；原客户详情标签与普通附件正常 | T01、T18 |

---

## 9. 验收用例 T01–T18（预期）

> 每条用例的实际执行记录（基线、账号、输入、实际结果、关联记录 ID、证据位置）在 W09 写入 `docs/verification.md`；业务逻辑尽量后端自动化，界面按上游约定手工走查。不得通过修改数据库把流程推进到下一步。集成测试可使用 Testcontainers（`mysql:8.0.46` + `redis:8.10.3-alpine`）或隔离演示库（`cordys-studio` + `D:/cordys-studio-data/`）。

**T01 基线与升级**
- 基线：空库安装、原版样例库升级（含 W01.3 客户/普通附件数据）。
- 角色/输入：管理员执行迁移/启动；甲登录查看客户与附件。
- 预期：两种库升级均成功（`cordys_crm_version` 最新）；原客户、联系人、普通附件可读可下载；新表/权限/标签迁移到位；重启后交付文件可下载；原有标签（客户详情）行为不变。关联：FR-44、FR-01、FR-31。

**T02 创建与可见性**
- 基线：客户「星河社团」对甲乙丙可见、丁可读但非交付成员。
- 角色/输入：甲创建项目并加入乙、丙；丁列表/详情/历史/附件探测；查询其他组织 ID。
- 预期：甲创建成功且为唯一负责人；乙丙可见；丁的项目列表 `total=0`、无项目名/数量泄漏；丁直接访问项目详情/历史/事件/附件全部 403（通用文案）；跨组织 ID 同样受限；原客户详情与普通附件正常。关联：FR-01、FR-02、FR-06、FR-07、FR-27。

**T03 成员配置**
- 基线：甲的项目 ACTIVE，已有乙（DELIVERER）、丙（REVIEWER）。
- 角色/输入：甲提交成员替换：① 跨组织用户；② 重复用户/重复角色；③ 包含负责人 `owner_id` 或 `OWNER` 角色；④ 移除唯一负责人（传空清单/不含 owner 的尝试改负责人）；⑤ 有里程碑 IN_REVIEW 时移除最后一名可用验收人；⑥ 合法增删改。
- 预期：①–⑤ 不生效（400/403），成员表与 owner 不变；⑥ 生效并 `project.lock_version+1`，成员变更事件记录；被加入者须同组织且客户可读；负责人始终不变。关联：FR-03、FR-04、FR-06。

**T04 首次提交**
- 基线：里程碑 OPEN，标准已写；甲乙丙可见；乙有可用临时 PDF+PNG。
- 角色/输入：乙提交说明、PDF、PNG、`requestId`、`expectedVersion`。
- 预期：恰好一条 V1（`revision_no=1`）；里程碑 `IN_REVIEW`、`current_revision_id=V1`、`lock_version=1`；`criteria_snapshot` 等于冻结标准；`delivery_revision_file` 两条、`sys_attachment.resource_id=V1`；文件可下载且 sha256 与源一致；事件 1 条（`REVISION_SUBMITTED`）、回执 1 条；甲再编辑里程碑标准失败（已冻结）。关联：FR-08、FR-09、FR-12、FR-13、FR-17。

**T05 非法提交**
- 基线：里程碑 OPEN/CHANGES_REQUESTED；存在他人临时文件、失效/过期临时 ID、已转正附件 ID、V1 已用 tempId、超限文件。
- 角色/输入：乙分别以空附件、重复附件 ID、失效/过期临时 ID、他人 tempId、V1 正式附件 ID、V1 用过的 tempId、超过数量/大小/非 PDF/PNG 提交。
- 预期：全部按约定拒绝（400/403，文案区分）；里程碑状态/版本/锁版本/事件/回执/附件无部分成功变化；临时文件未被转正或绑定；失败请求不留下 `delivery_revision` 或 `delivery_revision_file`。关联：FR-15、FR-16、FR-35、FR-41。

**T06 退回**
- 基线：V1 IN_REVIEW，锁 1。
- 角色/输入：丙先提交无理由/空白理由退回；再填写理由「活动日期应为 9 月 21 日，请更新 PDF 和预览图」退回（`expectedVersion=1`）。
- 预期：无理由失败（400）；有理由成功：V1 有且仅有一个 `REJECT` 决定（含 reason、reviewer_id、decided_at），状态 `CHANGES_REQUESTED`，锁 2，`current_revision_id` 仍为 V1；V1 文件/提交说明/标准快照保留；事件 `DECISION_REJECTED` 一条、回执一条。关联：FR-14、FR-18、FR-20、FR-39、FR-40。

**T07 重交**
- 基线：V1 已退回（CHANGES_REQUESTED，锁 2）。
- 角色/输入：乙提交新说明 + 修正后的 PDF/PNG + 新 `requestId`（`expectedVersion=2`）。
- 预期：生成 V2（`revision_no=2`，新 revisionId），状态 `IN_REVIEW`，锁 3，`current_revision_id=V2`；V1、V2 的版本 ID 与附件文件互不覆盖；V2 的 `criteria_snapshot` 与 V1 相同；历史能独立定位 V1 的 REJECT 理由与 V2 待审；事件/回执/附件行正确。关联：FR-09、FR-12、FR-13、FR-14、FR-39。

**T08 旧页面**
- 基线：V2 待审（锁 3）；已存在 V1 的 REJECT 决定。
- 角色/输入：丙对 V1 发送新的通过命令（不同 `requestId`，带旧/新 `expectedVersion` 尝试）；再模拟 `expectedVersion` 过期。
- 预期：请求被拒（409 `delivery.conflict.revision_changed` 或 `version_stale`）；V2 仍 `IN_REVIEW`；决定数、事件数、回执数、状态均不变；页面引导刷新，不自动通过 V2。关联：FR-21、FR-36、FR-42。

**T09 角色与自验**
- 基线：V2 待审；乙为提交人，丙为验收人；甲为负责人。
- 角色/输入：甲（负责人）尝试通过/退回；乙（交付成员）尝试通过/退回；甲把乙改为验收人后，乙尝试通过 V2；管理员（未加入项目）尝试查看/通过；伪造请求体 userId/ownerId。
- 预期：甲、乙均被拒（403 动作不允许）；即使乙被改为验收人，因其为 V2 提交人，仍被拒（403 `delivery.self_review.forbidden`）；管理员非成员仍 403；身份只认会话，伪造字段被忽略。关联：FR-03、FR-05、FR-06、FR-27。

**T10 通过与归档**
- 基线：存在多个里程碑：一个 ACCEPTED、一个未通过或零里程碑场景。
- 角色/输入：甲尝试归档（零里程碑/有未通过项）；补齐全部通过后归档；归档后尝试新增里程碑、成员变更、重交、对已通过版本再决定、再次归档、删除版本/决定。
- 预期：不满足条件时归档失败且项目仍 ACTIVE；全部 ACCEPTED 后归档成功（`ARCHIVED`、`project.lock_version+1`、事件）；归档后所有写操作 409/403，不产生新事件/版本/决定；历史/版本/决定/文件仍可读可下载；已 ACCEPTED 里程碑无新提交入口。关联：FR-10、FR-19、FR-23、FR-24、FR-25、FR-26、FR-36。

**T11 提交竞态**
- 基线：里程碑 OPEN/CHANGES_REQUESTED，锁值 L；准备两个独立会话/连接与独立临时文件（同为交付成员或同一成员两个请求）。
- 角色/输入：两个不同 `requestId` 同时提交相同 `expectedVersion=L`（用屏障同步起跑，非固定 sleep）。
- 预期：只有一个版本落库（`revision_no` 唯一）、一个成功事件、一个回执；另一请求收到 409；败方临时文件未绑定到任何版本、无孤儿 `sys_attachment`/`delivery_revision_file`；最终状态 `IN_REVIEW` 且锁 L+1；多轮重复结果稳定并清理数据。（实验 20 轮记录在 `docs/verification.md`）。关联：FR-36、FR-37、FR-39。

**T12 验收竞态**
- 基线：Vn IN_REVIEW，锁 L；两名有效验收人（丙、丙 2）均非提交人。
- 角色/输入：同时（屏障）对同一 Vn 分别发送通过/退回（及都通过两种场景），不同 `requestId`，`expectedVersion=L`。
- 预期：恰好一条 `delivery_decision`（`uk_org_revision` 生效）、一条成功事件、一个回执；最终状态与胜出请求一致（ACCEPTED 或 CHANGES_REQUESTED，锁 L+1）；败方 409 且无残留决定/事件；版本与文件无变化。重复 20 轮并逐轮清理。关联：FR-20、FR-36、FR-38。

**T13 幂等与重试**
- 基线：可提交里程碑 / 待审 Vn；乙、丙分别准备。
- 角色/输入：① 提交同键同载荷串行重试、响应丢失后重试、并发同键；② 验收同键同载荷串行/并发/响应丢失后重试；③ 同键异参（改说明/文件/理由/版本/动作）；④ 回执存在后撤销操作者权限（移出项目或改角色/客户不可读）再重放；⑤ 撤权后旧回执不返回数据。
- 预期：① ② 业务结果唯一（一条版本/决定/事件/回执），重试返回原结果引用（`replayed=true`），不产生重复记录；并发同键只有一次成功其余回放；③ 409/101409，不产生新记录；④ 先做权限校验，已撤权则 403，不回放旧数据；回执仅含结果引用。关联：FR-35、FR-42、FR-36。

**T14 故障回滚**
- 基线：使用测试夹具（集成测试/Mockito 或测试配置）让 `appendTemp` 第二个文件复制失败，以及让 `delivery_event`/回执插入失败；准备旧版本 V1 文件可读。
- 角色/输入：乙提交 V2 触发上述两种失败。
- 预期：数据库无新版本、无新 `delivery_revision_file`、无新事件/回执，里程碑状态/`current_revision_id`/`lock_version` 保持原值；旧版 V1 文件仍可访问；失败请求可能残留的新文件目录按候选 `revisionId`/请求号只读核对，无越权入口（接口 403/404），不按目录批量删除；测试记录对账结果与清理方式。关联：FR-16、FR-41、FR-35。

**T15 附件授权**
- 基线：V1/V2 已提交；成员甲乙丙、非成员丁、其他组织账号、已撤销成员（曾为成员后被移除/客户不可读）、管理员非成员。
- 角色/输入：分别访问 V1/V2 的 `/attachment/preview/{id}` 与 `/attachment/download/{id}`；尝试普通删除/替换/字段保存/审批清理路径影响版本附件。
- 预期：甲乙丙且客户可读时预览下载成功（内容与 sha256 一致）；丁、其他组织、已撤销成员、客户不可读用户、管理员非成员全部 403；预览（Cookie 认证）与下载（会话头）均被拒；普通删除/替换/`processTemp`/字段保存/审批清理不能修改或删除版本附件；未知/缺失资源的附件默认拒绝。关联：FR-17、FR-27、FR-28、FR-29、FR-30。

**T16 客户变动**
- 基线：项目 ACTIVE，成员甲乙丙，客户「星河社团」负责人为甲（或外部所有者）；另备已删除/合并候选客户与公海场景。
- 角色/输入：① 转交客户给新负责人（新负责人未加入项目）；② 移除乙的客户可见性/协作人到期；③ 客户转入公海；④ 对存在交付项目的客户执行删除、批量删除、合并、审批后删除；⑤ 客户缺失/不可读时访问项目与附件。
- 预期：① 新客户负责人未加入前列表空、直接访问 403；项目不自动移交；② 乙立即失去项目与附件访问（旧页面重新请求 403）；新增写请求失败；③ 转公海后旧成员不可读，访问拒绝；④ 删除/批量删除/合并均被拒并提示有交付历史（含已归档项目），不级联删除；审批后删除路径同样校验；⑤ 关联项目与附件默认拒绝。记录删除/合并策略验证结果。关联：FR-06、FR-28、FR-43、FR-44。

**T17 项目级并发**
- 基线：项目 ACTIVE；一个里程碑 OPEN（未通过）。
- 角色/输入：① 同时执行归档与新建里程碑（或提交）；② 撤销成员（更新成员清单）后，被撤销成员立即发起新的提交/验收/查看请求；③ 归档与成员变更并发。
- 预期：① 归档成功时不存在 OPEN 里程碑（若新建先成功则归档失败；若归档先成功则新建 409 `project_closed`），不会残留未通过项；② 被撤销成员的新写请求 403，不产生版本/决定/事件；③ 二者串行化，结果一致且无部分写入；项目行锁顺序符合 FR-36。关联：FR-04、FR-23、FR-25、FR-36。

**T18 完整手工演示**
- 基线：隔离演示库 + 独立文件目录（`cordys-studio` + `D:/cordys-studio-data/`）；独立浏览器会话/无痕窗口分别登录甲、乙、丙、丁。
- 角色/输入：按 §8.3 步骤 1–18 走完 V1 退回 → V2 通过 → 归档；过程中覆盖重复点击、慢响应/断网重试、切换客户（甲乙不同客户间切换）、抽屉打开很久后操作、重启前后端、丁直接访问文件、原客户标签与普通附件。
- 预期：全流程不靠手改数据库；保存各节点页面截图、请求/响应、关联 ID（projectId/milestoneId/revisionId/decisionId/attachmentId/eventId）；重复点击不重复生成版本/决定；超时显示「结果待确认」且重试幂等；切换客户无串数据；重启后两版文件与决定完整可对照；丁文件访问 403；原客户详情标签与普通附件正常；归档后只读。关联：FR-21、FR-22、FR-31–FR-34、FR-40、FR-42、FR-44。

> 说明：执行手册第 08 节的 P1 用例 C1–C4（公海领取回归）不属于首版 T01–T18，按第 8 周机动计划执行并单独记入 `docs/upstream-review.md`；本需求只记录阅读发现的 `validateDailyPickNum` 跨行竞态风险（见 [code-trace.md](./code-trace.md) §1.3），不在 W02 修改上游。

---

## 10. 关键决策与备选方案（摘要）

详细对比与理由见 [reuse-analysis.md](./reuse-analysis.md) §7，结论如下：

| 决策 | 结论 | 主要备选（未采用） |
| --- | --- | --- |
| D-1 项目载体 | 新建 `J/crm/delivery` 固定表模块 | 自定义表单模块；复用商机/合同 |
| D-2 验收引擎 | 独立 `delivery_decision`，不接入审批流；借鉴「先锁后读 + `READ_COMMITTED`」模式 | 复用审批流引擎；复用审批表 |
| D-3 版本附件 | `uploadTemp` + `appendTemp` + `delivery_revision_file`（`source_temp_id` 唯一、sha256） | 复用字段附件 `processTemp`；自建文件存储 |
| D-4 附件鉴权 | `AttachmentPermissionService` 增加专用交付分支，读/删分别判定，未知资源保持默认拒绝 | 新增全局 `ResourceAccessContextProvider`/`FormKey`；仅靠前端 |
| D-5 审计 | 新增 `delivery_event` 同事务 + `delivery_receipt` 幂等回执；可选叠加 `@OperationLog` 做运维留痕 | 复用 `LogService`（异步）/变更记录 |
| D-6 入口 | 客户详情独立内置标签 `CUSTOMER_DELIVERY`，不加一级菜单 | 一级菜单；客户表单自定义关联标签 |
| D-7 幂等 | `requestId` + 回执唯一键 + 规范化载荷哈希 | 前端禁用按钮；Redis/分布式锁 |
| D-8 并发 | 项目行 `FOR UPDATE` + 条件更新 + 唯一索引兜底，统一锁序 | 只靠唯一索引；分布式锁（P2 暂缓） |

---

## 11. 已知限制与待定事项

| 编号 | 事项 | 现状 / 首版约定 | 后续 |
| --- | --- | --- | --- |
| L-1 | 里程碑不可废弃 | 标准首次提交即冻结；不提供取消/废弃里程碑接口，标准写错需在提交前修正，或按原标准退回重交/通过后新建里程碑 | 若评审要求，再增 `CANCELLED` 状态与事件（需改状态机与测试） |
| L-2 | 负责人不可转移 | 项目创建者即负责人且不可更换；负责人被撤权时按计划由 CRM 管理者恢复合规访问后处理 | 自动移交/管理员接管列为未来需求 |
| L-3 | 创建项目不防重放 | `POST /project/add` 无 `requestId` 回执，重复点击可能建两个项目；前端禁用按钮 | 如需要，W03 再评估加回执（计划 06 明确不声称支持重放） |
| L-4 | 记录删除/合并后的历史 | 已阻止删除/合并有交付项目的客户；审批后删除等旁路需在实现时复核 | W03 钩子 + T16 验证；若发现旁路再补检查点 |
| L-5 | `appendTemp` 映射 | 当前只返回附件 ID 列表（按输入顺序）；W04 可加返回 `Map<tempId, attachmentId>` 的重载 | 不改原方法行为，加单测保护顺序映射 |
| L-6 | 临时文件 TTL/清理 | Redis 归属 TTL 1 天；每日 03:00 清空 tmp 目录；跨天未提交临时 ID 失效 | 提交前校验并提示重新上传；演示避开 03:00 |
| L-7 | 状态冲突编码 | 计划新增 `CrmHttpResultCode.CONFLICT(100409)` 与 `REQUEST_CONFLICT(101409)`（末三位 409 映射 HTTP 409）；若实现时不想改公共枚举，可退回模块 `DeliveryResultCode` + 异常处理器显式分支，需在 W05 先验证 | W05.1 前先补单测锁定错误码映射 |
| L-8 | 管理员语义 | 交付不设 admin 免成员特例；管理员需走正常被加入项目流程 | T09 补充断言；如业务坚持管理员可读，需单独评审并留审计 |
| L-9 | 客户详情存量标签配置 | 新增内置标签后存量组织 `ModuleForm.detailTabs` 的默认补齐方式待 W03.1 在真实库验证 | T01 升级用例覆盖 |

---

## 附录 A：需求来源对照（W02.1 → 本正式版）

| 原编号 | 来源 | 对应 FR |
| --- | --- | --- |
| R1 状态由业务动作驱动、每次迁移写日志 | Proofly M02 | FR-01、FR-10、FR-40 |
| R2 归档 ≠ 删除 | Proofly M02 | FR-24、FR-25 |
| R3 版本递增不可覆盖、每版独立文件 | Proofly M03 | FR-12、FR-13、FR-16 |
| R4 确认绑定具体版本、记录确认人/时间 | Proofly M07 | FR-18、FR-19、FR-22 |
| R5 确认幂等 | Proofly M07 | FR-35 |
| R6 已确认不可删、只能作废记录 | Proofly M07 | FR-20、FR-25、FR-26 |
| R7 确认前展示项目名/版本号/提示 | Proofly M07 | FR-22、FR-33 |
| R8 意见按版本隔离、退回使状态变更 | Proofly M06 | FR-14、FR-18、FR-22 |
| R9 已确认后不允许继续上传新版，返工须明确通道 | Proofly M03 | FR-19、FR-25、FR-26 |
| R10 审计落库不依赖 Redis、时间线可追溯 | Proofly M08 | FR-40 |
| R11 后台必须登录、身份/组织取自服务端、资源回查 | Proofly M01/M05 | FR-27、FR-28、FR-29 |
| R12 简单 RBAC + 租户/组织隔离；管理员不替代角色 | Proofly M01 | FR-03、FR-06、FR-27 |
| R13 文件元数据归属/哈希/角色；已确认文件不可删 | Proofly M04/M07 | FR-15、FR-16、FR-17、FR-30 |
| E1 角色分离与禁止自验 | 手册 05 | FR-05、FR-18、FR-19 |
| E2 每版仅一次决定、多验收人首决生效 | 手册 05/06 | FR-20、FR-38 |
| E3 提交/验收竞态条件更新 + 唯一索引 | 手册 06 | FR-36、FR-37、FR-38 |
| E4 请求幂等与回执、撤权后不回放 | 手册 06 | FR-35 |
| E5 旧版本/过期页面拒绝、不自动通过下一版 | 手册 05/06/07 | FR-21 |
| E6 首次提交冻结验收标准 | 手册 05/06 | FR-09 |
| E7 附件按版本回查权限；非成员拿 ID 也拒绝 | 手册 05/06/07 | FR-17、FR-29、FR-30 |
| E8 客户变动重新判权 | 手册 05 | FR-28、FR-43 |
| E9 费用/改稿轮次不进系统 | 手册 01/05 | §1.3 |

## 附录 B：术语与错误码速查

- 状态：项目 `ACTIVE / ARCHIVED`；里程碑 `OPEN / IN_REVIEW / CHANGES_REQUESTED / ACCEPTED`；决定 `APPROVE / REJECT`；角色 `OWNER / DELIVERER / REVIEWER`。
- 命令：`SUBMIT_REVISION`、`ADD_DECISION`（回执命令）；事件动作见 §6.3。
- 业务码：`100200` 成功；`100400` 参数/校验；`100401` 未登录；`100403` 无权限/不可见；`100404` 可见资源下子资源不存在；`100409` 状态冲突；`101409` 请求号复用；`100500` 临时故障/未知。
- 关键 i18n 键：`delivery.resource.invisible`、`delivery.action.forbidden`、`delivery.self_review.forbidden`、`delivery.conflict.revision_changed`、`delivery.conflict.milestone_closed`、`delivery.conflict.project_closed`、`delivery.conflict.version_stale`、`delivery.request.reused`、`delivery.temporary_failure`、`delivery.reason.required`、`delivery.file.invalid`、`delivery.not_found`。

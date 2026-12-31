# 数据模型（W03.4 定稿，W04.1、W04.2 增补）

> 范围：本文件随 W03.1 起持续维护，并在 W03.4 定稿 W03 阶段的数据模型、迁移与初始化记录。W03.1 落地 **项目、成员、里程碑** 三张表与 `DELIVERY:*` 权限标识；W03.2 落地创建/查询/成员/里程碑的服务层数据约定；W03.3 通过一次性初始化把「项目交付」内置详情标签补入已有组织；**W04.1** 按 [requirements.md](./requirements.md) §6.1 增补 **版本、版本附件、决定、事件、请求回执** 五张表（迁移 `1.10.4.1`）、状态迁移纯规则及创建/成员/里程碑事件回补；**W04.2** 落地提交命令服务（规范化载荷哈希、回执重放/请求号冲突、条件更新、事件与回执写入、测试夹具附件绑定，§12），无新迁移、无 HTTP 入口。所有表定义以 `backend/crm/src/main/resources/migration/` 下的 Flyway 脚本为准。

## 1. 迁移序号核对（W03.1 开工前）

| 核对项 | 结果 |
| --- | --- |
| 仓库迁移目录 | 仅 `backend/crm/src/main/resources/migration`；W03.1 开工前最新目录 `1.10.2`，最新脚本 `1.10.2/dml/V1.10.2_2_1__data.sql` |
| 已有样例库 `cordys-studio` | `cordys_crm_version` 当时最新 `1.10.2.2.1`，无 `1.10.3`；无 `delivery_*` 表 |
| 原版库 `cordys-crm` | 最新 `1.10.2.2.1`，无 `1.10.3`（本阶段不启动该库后端、不改该库） |
| 目录/代码中的 `1.10.3` | 未发现占用 |
| 结论 | 选用未占用序号 **`1.10.3`**：`1.10.3.1`（DDL）、`1.10.3.2`（权限 DML）；W04.1 起用 **`1.10.4`**（`1.10.4.1` 五表 DDL），W04.2 及以后从 `1.10.4` 之后的未占用序号继续 |

命名沿用 Flyway 默认版本解析（下划线作为版本分段）：`V1.10.3_1__delivery_init.sql` → `1.10.3.1`，`V1.10.3_2__delivery_permission.sql` → `1.10.3.2`。**未修改任何已发布脚本**；两库均未出现过 `1.10.2` 之后的版本号。

W03.4 复核（2026-12-28）：仓库迁移目录仍无 `1.10.3` 之后的脚本；集成测试在 Testcontainers 全新空库上由 Flyway 自动应用到 `1.10.3.2`，并断言三张交付表、`org_admin` 的 5 个 `DELIVERY:*` 权限与标签初始化键均存在（见 §10）。

W04.1 核对（2026-12-28）：开工前隔离库 `cordys-studio` 最新版本为 `1.10.3.2`（表数 172），仓库迁移目录无 `1.10.4`；选用未占用的 **`1.10.4.1`** 新建五张表（§3.5–§3.9）。升级后隔离库表数 172 → **177**，版本记录 `1.10.4.1 | delivery revision | success=1`（§11）。

## 2. 新增迁移文件

| 文件 | Flyway 版本 | 内容 | 验证 |
| --- | --- | --- | --- |
| `backend/crm/src/main/resources/migration/1.10.3/ddl/V1.10.3_1__delivery_init.sql` | `1.10.3.1` | `delivery_project`、`delivery_member`、`delivery_milestone` | 已有样例库升级（§5）；空库安装（§5、§10） |
| `backend/crm/src/main/resources/migration/1.10.3/dml/V1.10.3_2__delivery_permission.sql` | `1.10.3.2` | 内置角色 `org_admin`、`sales_manager`、`sales_staff` 各授予 5 个 `DELIVERY:*` 权限位（共 15 行） | 已有样例库升级（§5）；空库安装与 `org_admin` 5 行断言（§10） |
| `backend/crm/src/main/resources/migration/1.10.4/ddl/V1.10.4_1__delivery_revision.sql` | `1.10.4.1` | `delivery_revision`、`delivery_revision_file`、`delivery_decision`、`delivery_event`、`delivery_receipt` | 已有样例库升级（§5、§11）；空库安装与八表/索引断言（§10.1、§11） |

## 3. 表定义（W03.1 建 §3.1–§3.3；W04.1 增补 §3.5–§3.9）

通用约定（全部沿用上游已发布表的类型与风格）：

- 主键 `id VARCHAR(32) NOT NULL`（由 `IDGenerator.nextStr()` 生成）；`organization_id VARCHAR(32) NOT NULL`；不建物理外键（与上游一致，跨表读取必须同时核对组织与父子关系）。
- 时间 `BIGINT` 毫秒时间戳；审计列 `create_time` / `update_time` / `create_user` / `update_user` 均为 `NOT NULL`。
- `ENGINE=InnoDB`，`DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci`。
- 枚举用 `VARCHAR` 存字符串（不存序号），取值由服务层校验；状态只由业务命令推动。

### 3.1 `delivery_project`（交付项目）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 项目 ID |
| `customer_id` | VARCHAR(32) | NOT NULL | 所属客户 ID（同组织） |
| `name` | VARCHAR(100) | NOT NULL | 项目名称（服务层去空白校验非空、≤100） |
| `owner_id` | VARCHAR(32) | NOT NULL | 负责人 ID（唯一负责人，创建时绑定会话用户；成员表不含负责人） |
| `status` | VARCHAR(20) | NOT NULL DEFAULT `'ACTIVE'` | `ACTIVE` / `ARCHIVED` |
| `lock_version` | INT | NOT NULL DEFAULT 0 | 并发锁版本；成员替换、归档等项目级写 +1 |
| `organization_id` | VARCHAR(32) | NOT NULL | 组织 ID |
| `create_time` / `update_time` | BIGINT | NOT NULL | 创建 / 更新时间 |
| `create_user` / `update_user` | VARCHAR(32) | NOT NULL | 创建 / 更新人 |

索引：`idx_org_customer(organization_id, customer_id, update_time, id)`（按客户查项目列表、稳定排序；前缀可服务客户删除/合并前的存在性检查）、`idx_org_owner(organization_id, owner_id)`。

### 3.2 `delivery_member`（交付项目成员）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 成员行 ID |
| `project_id` | VARCHAR(32) | NOT NULL | 项目 ID |
| `user_id` | VARCHAR(32) | NOT NULL | 用户 ID |
| `role` | VARCHAR(20) | NOT NULL | `DELIVERER`（交付成员）/ `REVIEWER`（验收人） |
| `organization_id` | VARCHAR(32) | NOT NULL | 组织 ID |
| `create_time` / `update_time` | BIGINT | NOT NULL | 创建 / 更新时间 |
| `create_user` / `update_user` | VARCHAR(32) | NOT NULL | 创建 / 更新人 |

约束：`UNIQUE KEY uk_org_project_user(organization_id, project_id, user_id)` —— 同一用户同一项目仅一行（同一用户不能既是交付成员又是验收人）；不存负责人，服务层拒绝 `user_id = owner_id` 与 `OWNER` 角色。

### 3.3 `delivery_milestone`（交付里程碑）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 里程碑 ID |
| `project_id` | VARCHAR(32) | NOT NULL | 所属项目 ID |
| `title` | VARCHAR(100) | NOT NULL | 标题（服务层去空白校验非空、≤100） |
| `criteria` | TEXT | NOT NULL | 验收标准（≤2000；首次提交时冻结到 `delivery_revision.criteria_snapshot`） |
| `status` | VARCHAR(30) | NOT NULL DEFAULT `'OPEN'` | `OPEN` / `IN_REVIEW` / `CHANGES_REQUESTED` / `ACCEPTED` |
| `current_revision_id` | VARCHAR(32) | NULL | 当前待审版本 ID；W03 阶段为 NULL，W04.1 建 `delivery_revision`，W04.2 提交命令已首次写入（§12） |
| `accepted_revision_id` | VARCHAR(32) | NULL | 已通过版本 ID；仅通过时写入 |
| `revision_no` | INT | NOT NULL DEFAULT 0 | 已生成的最高版本序号（对外展示 V1、V2…；`OPEN` 时为 0） |
| `lock_version` | INT | NOT NULL DEFAULT 0 | 并发锁版本；提交/退回/通过各 +1 |
| `organization_id` | VARCHAR(32) | NOT NULL | 组织 ID |
| `create_time` / `update_time` | BIGINT | NOT NULL | 创建 / 更新时间 |
| `create_user` / `update_user` | VARCHAR(32) | NOT NULL | 创建 / 更新人 |

索引：`idx_org_project_status(organization_id, project_id, status)`（按项目列里程碑、统计已通过数、归档前检查是否存在未通过里程碑）。

> `current_revision_id` / `accepted_revision_id` 在 W03.1 先建为可空列（无物理外键），W04.1 建 `delivery_revision` 后仍由服务层按组织+父子关系核对，不补物理外键；首次写入在 W04.2 提交命令（`current_revision_id`，已落地 §12）与 W05.1 通过命令（`accepted_revision_id`）。W03.4 集成测试中仅以夹具写入里程碑 `status` 验证列表计数子查询，不通过修改数据库推进业务状态。

### 3.4 与 `requirements.md` §6.1 的差异

| 项 | 设计稿 | 实现 | 原因 |
| --- | --- | --- | --- |
| `delivery_member.idx_org_project` | 列出 | 未建 | `uk_org_project_user` 的最左前缀 `(organization_id, project_id)` 已覆盖按项目查询，避免冗余索引 |
| `delivery_milestone.idx_org_project` | 列出 | 未建 | `idx_org_project_status` 的最左前缀 `(organization_id, project_id)` 已覆盖 |
| `delivery_revision.idx_org_milestone` | 列出 | 未建 | `uk_org_milestone_revision` 的最左前缀 `(organization_id, milestone_id)` 已覆盖按里程碑查询（W04.1 核对） |
| `delivery_decision` 的 `REJECT reason` CHECK | 可选 | 未建 | 由服务层校验 `REJECT` 原因必填（≤500），与既有表风格一致，不建物理 CHECK |
| 不可变表审计列 | 可只保留 `create_time/create_user` | 保留四列 | `delivery_revision/revision_file/decision/event/receipt` 统一沿用 `create_time/update_time/create_user/update_user`，与 `BaseModel` 映射一致；写入后不提供更新接口 |
| 表范围 | 8 张 | W03 阶段 3 张，**W04.1 起 8 张** | 按执行手册：W03.1 只建项目/成员/里程碑，W04.1 建版本/版本附件/决定/事件/回执 |

`requirements.md` §6.1 对应行已同步注明（成员/里程碑/版本三处索引说明）。

### 3.5 `delivery_revision`（交付版本，W04.1）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 版本 ID |
| `milestone_id` | VARCHAR(32) | NOT NULL | 所属里程碑 ID（同组织） |
| `revision_no` | INT | NOT NULL | 业务版本序号 V1、V2…（首次提交为 1，按里程碑递增） |
| `summary` | VARCHAR(1000) | NOT NULL | 提交说明（服务层去空白非空、≤1000） |
| `criteria_snapshot` | TEXT | NOT NULL | 首次提交冻结的验收标准快照；后续版本沿用同一冻结值 |
| `submitted_by` | VARCHAR(32) | NOT NULL | 提交人 ID（交付成员 `DELIVERER`） |
| `submitted_at` | BIGINT | NOT NULL | 提交时间（毫秒时间戳） |
| `organization_id` / `create_time` / `update_time` / `create_user` / `update_user` | 同通用约定 | NOT NULL | 组织与审计列 |

约束：`UNIQUE KEY uk_org_milestone_revision(organization_id, milestone_id, revision_no)` —— 同一里程碑版本序号唯一，也用于按里程碑读取版本；版本行创建后不更新、不删除，不提供重挂旧资源 ID 的接口。

### 3.6 `delivery_revision_file`（版本附件，W04.1）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 版本附件行 ID |
| `revision_id` | VARCHAR(32) | NOT NULL | 所属版本 ID |
| `attachment_id` | VARCHAR(32) | NOT NULL | 正式附件 ID（`sys_attachment.id`，该行 `resource_id = revision_id`、同组织） |
| `source_temp_id` | VARCHAR(32) | NOT NULL | 来源临时文件 ID（临时上传由 `IDGenerator.nextStr()` 生成） |
| `file_name` | VARCHAR(255) | NOT NULL | 文件名（对应 `sys_attachment.name` 长度） |
| `size` | BIGINT | NOT NULL | 文件大小（字节） |
| `sha256` | CHAR(64) | NOT NULL | 文件 SHA-256（内容核对与残留/重复提交对账） |
| `organization_id` / `create_time` / `update_time` / `create_user` / `update_user` | 同通用约定 | NOT NULL | 组织与审计列 |

约束：`UNIQUE KEY uk_attachment_id(attachment_id)`（一个正式附件只属于一个版本）、`UNIQUE KEY uk_source_temp_id(source_temp_id)`（临时文件不可跨版本/跨资源复用）、`KEY idx_org_revision(organization_id, revision_id)`（按版本读取附件清单）。版本附件创建后不可修改、删除、替换或重挂；不向交付资源调用 `processTemp`。

### 3.7 `delivery_decision`（验收决定，W04.1）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 决定 ID |
| `revision_id` | VARCHAR(32) | NOT NULL | 被决定的版本 ID |
| `result` | VARCHAR(20) | NOT NULL | `APPROVE`（通过）/ `REJECT`（退回） |
| `reason` | VARCHAR(500) | NULL | 退回原因（`REJECT` 必填、去空白非空）或通过备注（可选） |
| `reviewer_id` | VARCHAR(32) | NOT NULL | 验收人 ID（项目 `REVIEWER`，且 ≠ 该版本 `submitted_by`） |
| `decided_at` | BIGINT | NOT NULL | 决定时间（毫秒时间戳） |
| `organization_id` / `create_time` / `update_time` / `create_user` / `update_user` | 同通用约定 | NOT NULL | 组织与审计列 |

约束：`UNIQUE KEY uk_org_revision(organization_id, revision_id)` —— **每版最多一个决定**（首个有效决定生效）；决定写入即事实，无修改/撤销/删除接口；`REJECT` 原因必填由服务层校验（未建物理 CHECK，见 §3.4）。

### 3.8 `delivery_event`（交付事件，W04.1）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 事件 ID |
| `project_id` | VARCHAR(32) | NOT NULL | 所属项目 ID |
| `milestone_id` | VARCHAR(32) | NULL | 关联里程碑 ID（项目/成员事件为 NULL） |
| `revision_id` | VARCHAR(32) | NULL | 关联版本 ID（提交/验收事件填写） |
| `actor_id` | VARCHAR(32) | NOT NULL | 操作人 ID（同时写入创建人/更新人） |
| `action` | VARCHAR(40) | NOT NULL | 事件动作，取值见 requirements §6.3（10 个枚举） |
| `before_state` | VARCHAR(30) | NULL | 变更前项目或里程碑状态（创建/成员事件为 NULL） |
| `after_state` | VARCHAR(30) | NULL | 变更后项目或里程碑状态 |
| `request_id` | VARCHAR(64) | NULL | 客户端请求号（仅提交/验收命令填写） |
| `detail` | TEXT | NULL | JSON 摘要（成员新增/移除：`{"userId","role"}`；角色变更：`{"userId","fromRole","toRole"}`） |
| `organization_id` / `create_time` / `update_time` / `create_user` / `update_user` | 同通用约定 | NOT NULL | 组织与审计列 |

索引：`idx_org_project_time(organization_id, project_id, create_time, id)`（项目时间线按时间倒序）。成功事件与业务写同事务提交，失败回滚不留下成功事件。

### 3.9 `delivery_receipt`（请求回执，W04.1）

| 列 | 类型 | 约束 / 默认 | 说明 |
| --- | --- | --- | --- |
| `id` | VARCHAR(32) | PK | 回执行 ID |
| `actor_id` | VARCHAR(32) | NOT NULL | 操作人 ID |
| `command` | VARCHAR(30) | NOT NULL | `SUBMIT_REVISION`（提交版本）/ `ADD_DECISION`（验收） |
| `request_id` | VARCHAR(64) | NOT NULL | 客户端请求号（8–64 位 `[A-Za-z0-9_-]`） |
| `payload_hash` | CHAR(64) | NOT NULL | 规范化载荷 SHA-256（同键同载荷回放、异载荷 409 请求号复用） |
| `result_ref` | VARCHAR(32) | NOT NULL | 结果引用（提交=版本 ID，验收=决定 ID） |
| `organization_id` / `create_time` / `update_time` / `create_user` / `update_user` | 同通用约定 | NOT NULL | 组织与审计列 |

约束：`UNIQUE KEY uk_org_actor_command_request(organization_id, actor_id, command, request_id)` —— 同一用户同一命令同一请求号只写一行回执；只保存载荷哈希与结果引用，不保存敏感响应体。W04.1 只建表与结构；W04.2 已落地提交命令（`SUBMIT_REVISION`）回执写入、同请求重放与 409/101409 请求号复用校验（§12），验收命令（`ADD_DECISION`）回执在 W05.1 落地。

## 4. 权限标识与默认授权

| 权限 ID | 名称（zh / en） | 用途（模块准入） |
| --- | --- | --- |
| `DELIVERY:READ` | 查看交付 / View Delivery | 客户详情「项目交付」标签、项目列表/详情/历史/时间线/下载 |
| `DELIVERY:ADD` | 创建项目 / Create Project | 创建交付项目（负责人固定为会话用户） |
| `DELIVERY:UPDATE` | 配置与归档 / Configure & Archive | 成员配置、里程碑新增/编辑、归档 |
| `DELIVERY:SUBMIT` | 提交版本 / Submit Revision | 交付成员提交/重交版本 |
| `DELIVERY:REVIEW` | 内部验收 / Internal Acceptance | 验收人通过/退回 |

- **定义位置**：`backend/crm/src/main/resources/permission.json` 新增一级组 `DELIVERY`（名称 `permission.delivery.name`）与二级组 `DELIVERY_PROJECT`（`permission.delivery_project.name`）；文案在 `i18n/cordys-crm_zh_CN.properties` / `cordys-crm_en_US.properties` 新增 7 个键；Java 常量在 `PermissionConstants.DELIVERY_*`。
- **默认授权**（`V1.10.3_2__delivery_permission.sql`）：`org_admin`、`sales_manager`、`sales_staff` 三个内置角色各 5 个权限位（共 15 行）。`sales_staff` 一并授予 `REVIEW`，原因是演示中丙使用内置销售角色担任内部验收人；权限位只做模块准入，实际能否验收仍由项目角色 `REVIEWER` + 禁止自验 + 状态条件决定（FR-06、FR-18）。自定义角色由管理员在「角色权限」页勾选；升级后既有自定义角色默认无 `DELIVERY:*`，需手工授权。
- **管理员不免项目角色**：`org_admin` 即使拥有全部 5 个权限位，也不自动成为任一项目的负责人/成员；项目内动作仍按 `delivery_member` 与 `owner_id` 判定（FR-06、复用分析 §5）。
- W03.4 集成测试在全新库上断言 `org_admin` 的 5 个 `DELIVERY:*` 权限行存在；并以独立临时角色/用户验证「缺 `DELIVERY:ADD` / `DELIVERY:READ` → 403」与「有 `DELIVERY:READ` 但客户不可读 → 403 通用文案」。

## 5. 升级验证结果（2026-12-25；W03.4 复核）

| 场景 | 过程 | 结果 |
| --- | --- | --- |
| 已有样例库 `cordys-studio`（含 W01.3 客户与普通附件） | 重新构建 `app-main.jar` 后以 `D:/cordys-studio-data/conf/cordys-crm.properties` 启动（8081） | Flyway 自动应用 `1.10.3.1 delivery init`、`1.10.3.2 delivery permission`（0.121s）；表数 169 → **172**；`delivery_project/member/milestone` 及索引存在；三个内置角色各 5 条 `DELIVERY:*`；原客户「青禾摄影工作室（W01.3 模拟客户）」与附件 `536482827345076225`（92 字节，SHA-256 `8204a1f3…`）读写正常 |
| 全新空库 `cordys-studio-empty-w031`（临时验证库，验证后已删除） | 建 utf8mb4 空库，以临时配置在 `--server.port=8082` 启动新 jar | Flyway 从空库应用 **171 个迁移**，完成于 `1.10.3.2`（8.629s）；表数 **172**；3 个内置角色各 5 条 `DELIVERY:*`；服务正常监听 8082；验证后停止进程并删除临时库与临时配置（保留日志 `D:/cordys-studio-data/logs/backend-empty-w031.log`） |
| 原版库 `cordys-crm` | 本阶段未启动、未迁移 | 保持 `1.10.2.2.1`，未被改动 |
| 权限接口 | `GET /role/permission/setting` 与 `GET /role/get/org_admin`（admin 登录，直连 8081） | 权限定义 14 个一级组，新增「项目交付」组及 5 个中文权限名；`org_admin` 的 `DELIVERY` 组 `enable=true`、5 个权限均为 `enable=true` |
| 空库安装（W03.4 集成测试） | `DeliveryProjectControllerTests#freshDatabaseAppliesDeliveryMigrationsAndDetailTabInit`，Testcontainers `mysql:8.0.46` + `redis:8.10.3-alpine` 全新实例 | W03.4 时 Flyway 应用到 `1.10.3.2`、三表存在、`org_admin` 5 条 `DELIVERY:*`、`sys_parameter` 存在 `init.delivery.detail.tab=done`；W04.1 复跑更新为应用到 **`1.10.4.1`**、八张交付表与 7 个命名索引存在（§11） |
| 已有样例库 `cordys-studio` 升级到 `1.10.4.1`（W04.1，2026-12-28 17:15） | 停旧后端 → 重建 `app-main.jar` → 以同一隔离配置重启 8081 | Flyway 自动应用 `1.10.4.1 delivery revision`（0.167s）；表数 172 → **177**；`delivery_revision/revision_file/decision/event/receipt` 五表与唯一/普通索引存在；`delivery_event` 0 行；W01.3 客户 `536482835935010816` 与附件 `536482827345076225` 仍在；`/health` 返回 401（应用正常响应） |

## 6. 后续约束（W04.3 起）

1. W03.2 服务层写 `delivery_project` / `delivery_member` / `delivery_milestone` 时必须显式写 `organization_id` 与四个审计字段；`id` 用 `IDGenerator.nextStr()`。
2. 里程碑创建时 `status='OPEN'`、`revision_no=0`、`lock_version=0`、`current_revision_id`/`accepted_revision_id` 为 `NULL`；提交前不可写版本列。
3. 成员全量替换在项目行锁（`delivery_project` `SELECT … FOR UPDATE`）内完成，`lock_version` 条件更新；`uk_org_project_user` 兜底。
4. W04.1 已按 `1.10.4.1` 新建 `delivery_revision` 等 5 张表，以 `current_revision_id`/`accepted_revision_id` 关联版本、不补物理外键；W04.2 提交命令已首次写入 `current_revision_id` 并条件更新 `status/revision_no/lock_version`（§12），无新增迁移。
5. 权限位变更只影响角色配置；不要在前端用 `DELIVERY:*` 代替项目角色判断，最终判权统一在 `DeliveryAccessService`。
6. W04.1 已通过 `DeliveryEventService` 回补 `PROJECT_CREATED`、`MEMBER_ADDED`/`MEMBER_REMOVED`/`MEMBER_ROLE_CHANGED`、`MILESTONE_CREATED`（与业务写同事务）；W04.2 提交命令已写 `REVISION_SUBMITTED`（`before/after` 为里程碑状态，带 `revision_id`/`request_id`，§12）；W05.1 在验收/归档事务内继续写 `DECISION_REJECTED`/`DECISION_APPROVED`、`PROJECT_ARCHIVED`，并在 `request_id` 列写请求号。
7. 状态迁移统一调用 `DeliveryWorkflowRules`（`transition`/`requireExpectedVersion`/`requireMilestoneEditable`/`requireArchivable`/`requireNotSelfReview`），不要在服务层散落状态字符串判断；首次提交用 `resolveCriteriaSnapshot(0, criteria, null)` 取得冻结值，后续版本必须传入上一版本 `criteria_snapshot` 并沿用同一值。
8. `delivery_revision`、`delivery_revision_file`、`delivery_decision`、`delivery_receipt`、`delivery_event` 为事实记录，不提供更新/删除接口；只有 `delivery_project` 与 `delivery_milestone` 通过条件更新迁移状态与锁版本。
9. W04.3 起生产上下文注册 `DeliveryRevisionFileBinderImpl`（复用 `AttachmentService.appendTemp` 转正，`sys_attachment.resource_id=revisionId`，写 `delivery_revision_file`）；提交在事务锁前校验临时文件归属/有效期/PDF·PNG 扩展名与文件头/单文件 ≤20MB/单版本合计 ≤40MB/非已转正或已使用，回执命中时同键同载荷回放优先于临时文件失效。HTTP 提交入口仍在 W04.4 开放；提交/验收命令必须保持「权限 → 回执 → 状态」顺序、`READ_COMMITTED` + `REQUIRES_NEW` 事务边界，以及回执唯一键冲突回滚后在新事务重查回执。
10. 交付版本正式附件走独立权限分支（`DeliveryAttachmentPermissionService`，由 `AttachmentPermissionService` 识别 `sys_attachment.resource_id` 是否指向 `delivery_revision.id`）：读取要求附件与版本同组织、里程碑/项目存在且同组织、当前用户为项目负责人或项目成员、当前客户可读；缺失/跨组织/非成员/客户不可读一律 403。写入（`delete`/`deleteForResourceCleanup`/`processTemp`/`batchCopyOfIdMap` 及普通字段保存触发的转存）对版本附件恒返回 403 `delivery.file.immutable`；版本附件只通过 `appendTemp` 专用绑定路径创建，不暴露删除/清理入口。

## 7. W03.2 服务层落地约定（2026-12-28）

| 项 | 落地方式 |
| --- | --- |
| 项目创建 | `DeliveryProjectService.addProject`：`owner_id`/组织/审计列只取会话；名称 `trim` 后 1–100；客户同组织且经上游 `CUSTOMER_MANAGEMENT_READ` 校验可读、非公海（`in_shared_pool`）；写 `delivery_project` 一行，`status=ACTIVE`、`lock_version=0` |
| 按客户分页 | `ExtDeliveryProjectMapper.pageProjects`：`WHERE organization_id=? AND customer_id=? AND (owner_id=? OR EXISTS member)`；`keyword` 对 `name` 模糊；排序 `update_time DESC, id DESC`；`milestoneTotal/acceptedCount` 相关子查询计数；负责人名经 `UserQueryService.getUserNameMap` 批量补齐；空结果 `total=0` |
| 成员全量替换 | `DeliveryProjectService.saveMembers`：锁项目行 → 可见性/客户可读/负责人 → ACTIVE → `expectedVersion == lock_version` → 成员校验（仅 `DELIVERER/REVIEWER`、同组织、客户可读、无重复、不含负责人、有待审里程碑须留 `REVIEWER`）→ `increaseLockVersion` 条件更新（必须 1 行）→ `deleteByProject` + `batchInsert` 新清单 |
| 里程碑新增 | `DeliveryMilestoneService.addMilestone`：锁项目行 → 可见性/客户可读/负责人 → ACTIVE → 插入 `status=OPEN`、`revision_no=0`、`lock_version=0`、版本 ID 列为空；不改项目 `lock_version` |
| 错误分层 | 参数 `400/100400`（`delivery.param.*`）；不可见/角色不允许 `403/100403`（`delivery.resource.invisible` / `delivery.action.forbidden` / `delivery.customer.in_pool`）；状态或版本冲突 `409/100409`（`delivery.conflict.project_closed` / `delivery.conflict.version_stale`）；具体文案在 `messageDetail` |
| 暂缓项 | `delivery_event` 在 W04.1 建表后补写 `PROJECT_CREATED`、`MEMBER_*`、`MILESTONE_CREATED` 事件；`delivery_receipt`、`REQUEST_CONFLICT(101409)` 留待 W05；目标成员的审批状态逐人校验留待 W07 复查 |

## 8. W03.3 详情标签初始化数据变更（2026-12-28）

| 项 | 内容 |
| --- | --- |
| 内置标签枚举 | `InternalDetailTab.CUSTOMER_DELIVERY(FormKey.CUSTOMER, "module.form.detail_tab.delivery", null, null)`；中英 i18n 键 `module.form.detail_tab.delivery` = `项目交付` / `Project Delivery` |
| 配置存储 | `sys_module_form_blob` 中 `CUSTOMER` 表单配置的 `prop.detailTabs` 末项补入 `{internalKey: "CUSTOMER_DELIVERY", name: "module.form.detail_tab.delivery", enable: true, relatedForm: null, relatedField: null}`；库内保存 i18n 键，读取时按请求语言解析为展示名 |
| 一次性初始化 | `DataInitService` 新增键 `init.delivery.detail.tab`（`sys_parameter.param_key`，`param_value='done'`），调用 `moduleFormService::initInternalDetailTabs`，只补齐缺失的内置标签，不覆盖已有组织的改名/启停配置 |
| 无 SQL 迁移 | 本变更不新增迁移脚本，不改已发布 `1.10.3.*`；升级/重启时由应用启动初始化完成 |
| 验证 | 隔离库重启后 `sys_parameter` 出现 `init.delivery.detail.tab=done`；`GET /account/module/form` 的 `detailTabs` 含「项目交付」；全新 Testcontainers 库由集成测试断言该初始化键存在（§10） |

## 9. 迁移与恢复步骤（W03.4 定稿）

### 9.1 升级前准备

1. 停止 8081 后端进程，确认没有正在执行的交付写请求。
2. 备份业务库（示例，口令从仓库外配置读取，不写入脚本）：
   `mysqldump --single-transaction --routines --triggers -h 127.0.0.1 -P 3306 -u <user> -p <db> > cordys-before-1.10.3.sql`
3. 备份文件目录（默认 `D:/cordys-studio-data/files`）与当前 `app-main.jar`。

### 9.2 已有库升级

1. 替换 `backend/app/target/app-main.jar` 为包含 W03.3/W03.4 代码的构建产物。
2. 使用仓库外配置启动：`java -Xmx768m -Dfile.encoding=UTF-8 -jar backend/app/target/app-main.jar --spring.config.additional-location=file:D:/cordys-studio-data/conf/cordys-crm.properties`。
3. 启动时 Flyway 自动应用未执行的 `1.10.3.1`（建三表）、`1.10.3.2`（15 行角色权限）；随后 `DataInitService` 执行 `init.delivery.detail.tab`，为已有组织补入 `CUSTOMER_DELIVERY` 标签并写入 `sys_parameter`。
4. 只读核验（§9.4）通过后，再放行前端访问；原客户、普通附件、原有客户详情标签保持可用。

### 9.3 全新空库安装

1. 创建 `utf8mb4` / `utf8mb4_general_ci` 空库与独立应用账户。
2. 以空库配置启动后端；Flyway 从空库顺序应用全部迁移至 `1.10.3.2`（W03.1 实测 171 个迁移、8.629s），并完成全部一次性初始化。
3. W03.4 集成测试每次在全新 Testcontainers MySQL 上重复该路径，验证迁移、权限与初始化键（§10）。

### 9.4 恢复与回退

- Flyway 为前向迁移：**不要手工删除 `cordys_crm_version` 记录或修改已发布脚本**。
- 回退到升级前：停后端 → 恢复 §9.1 的数据库备份（或删除重建库后导入）→ 恢复旧 `app-main.jar` 与文件目录备份 → 启动核对原客户/附件。
- 仅需重跑标签初始化（如初始化异常中断且 `sys_parameter` 未落键）：确认该键不存在或删除 `param_key='init.delivery.detail.tab'` 后重启；`initInternalDetailTabs` 幂等，只补缺失内置标签，保留已有改名/启停。这是运维恢复手段，不用于推进业务状态。
- 业务数据清理：集成测试在 `@AfterEach` 内按项目/客户/用户 ID 精确删除并清空权限缓存，不按目录或通配符批量删除；演示环境烟测数据按 ID 清理，清理前可用下列查询核对。

### 9.5 只读核验 SQL

```sql
-- 迁移版本与成功状态
SELECT installed_rank, version, description, success
FROM cordys_crm_version ORDER BY installed_rank DESC LIMIT 5;

-- 交付表（W04.1 后为八张：project/member/milestone/revision/revision_file/decision/event/receipt）
SELECT table_name FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name LIKE 'delivery\_%';

-- 内置角色默认权限（升级后每角色应为 5 行）
SELECT role_id, COUNT(1) AS cnt FROM sys_role_permission
WHERE permission_id LIKE 'DELIVERY:%' GROUP BY role_id;

-- 标签一次性初始化键
SELECT param_key, param_value FROM sys_parameter
WHERE param_key IN ('init.form.detail.tabs', 'init.delivery.detail.tab');
```

## 10. W03.4 集成测试与联调证据

### 10.1 集成测试（真实 MySQL + Redis 容器）

新增 `backend/crm/src/test/java/cn/cordys/crm/delivery/controller/DeliveryProjectControllerTests.java`（继承 `BaseTest`，`@Tag("integration")` 自动继承），共 **10** 个用例：

| 用例 | 覆盖规则 / 负例 |
| --- | --- |
| `freshDatabaseAppliesDeliveryMigrationsAndDetailTabInit` | 空库 Flyway 到 `1.10.3.2`；三表存在；`org_admin` 5 个 `DELIVERY:*`；`init.delivery.detail.tab=done` |
| `addProjectPersistsSessionOwnerAndIsReturnedByPage` | 创建成功响应与落库字段（`owner_id`/组织/审计/`ACTIVE`/`lock_version=0`/名称去空白）；列表读出负责人名、计数与更新时间 |
| `addProjectValidatesNameBoundariesAndCustomerPresence` | 空白名、缺失名、101 字符 → 400 文案；100 字符边界成功；缺客户 → 400；失败不落库 |
| `addProjectRejectsUnknownCrossOrgPoolAndUnreadableCustomers` | 未知客户、跨组织客户、公海客户（专用文案）、无客户读权限用户 → 403 且不落库 |
| `addProjectRequiresAddPermissionAndIgnoresClientSuppliedIdentity` | 缺 `DELIVERY:ADD` → 403；伪造 `ownerId/organizationId/id` 被忽略，负责人/组织/创建人取会话；撤销权限后再次 403 |
| `pageReturnsOnlyVisibleProjectsAndNonMemberGetsEmptyResult` | 负责人/成员可见；加入成员后成员仅见其项目；非成员客户可读时返回 `total=0/list=[]`，响应体不含项目 ID 与名称；负责人名批量补齐 |
| `pageCountsMilestonesPerProjectAndPaginatesStably` | 每项目里程碑总数/已通过数子查询；`pageSize=2` 两页合计无重复；关键字去空白模糊匹配、空结果 |
| `pageValidatesInputAndRejectsInvisibleCustomers` | 缺客户 → 400；未知客户/跨组织客户 → 403 同一通用文案；`current=0`、`pageSize=0` → 400 |
| `pageRequiresReadPermissionAndReadableCustomer` | 缺 `DELIVERY:READ` → 403；仅 `DELIVERY:READ` 但客户不可读 → 403 通用文案；两者齐备但非成员 → 200 空列表；撤销后 403 |
| `saveMembersEnforcesOwnerVersionAndRosterRules` | 成员替换 0→1→2→3 锁版本；非负责人成员 → 403 动作不允许；非成员 → 403 通用文案；过期版本 → 409；含负责人/重复用户/`OWNER` 角色/非组织用户 → 400 且清单与锁不变；合法替换与清空生效，负责人始终不变 |

测试隔离：每个用例自建客户、项目、独立角色与用户（角色 `data_scope=ALL`、按用例授予权限并清理缓存），在 `@AfterEach` 删除成员、里程碑、项目、客户、用户角色/组织关系/用户与角色权限。

### 10.2 执行记录（2026-12-28）

- 环境：Docker Desktop 29.8.2（linux 引擎），镜像 `mysql:8.0.46`、`redis:8.10.3-alpine`、`testcontainers/ryuk:0.14.0` 已存在。
- 定向集成测试命令：
  `TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl crm -am test -Dtest=DeliveryProjectControllerTests -Dsurefire.failIfNoSpecifiedTests=false -DskipAntRunForJenkins`
  → `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（100.9s）。
- 全量非集成单测（同批改动后复核）：
  `TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl crm -am test -DexcludedGroups=integration -DskipAntRunForJenkins`
  → `Tests run: 2365, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 说明：集成测试使用临时容器，用例结束即销毁；未写入隔离演示库 `cordys-studio`，原版库 `cordys-crm` 未启动、未改动。

### 10.3 第一张前后端联调截图（已纳入仓库）

以下截图来自 W03.3 联调（前端 `5173` + 隔离后端 `8081` + 隔离库 `cordys-studio`，Edge 无头 1600×1000，操作账号为管理员与临时非成员用户；烟测数据与临时用户已清理，详见 `docs/baseline.md` §14）。截图文件位于 `docs/screenshots/w03/`：

| 文件 | 内容 |
| --- | --- |
| `w03_01_delivery_empty.png` | 客户详情「项目交付」标签初始空态：共 0 个项目 / 暂无交付项目 |
| `w03_02_create_modal.png` | 「新建项目」弹窗与名称输入校验 |
| `w03_03_project_created.png` | **首张前后端联调主截图**：创建「星河社团-招新海报」成功，列表显示负责人 Administrator、`0 / 0`、进行中、更新时间 |
| `w03_04_after_reload.png` | 页面刷新后重新从数据库读出同一项目 |
| `w03_05_nonmember_empty.png` | 临时非成员（客户可读但未加入项目）看到「共 0 个项目 / 暂无交付项目」，无项目名称泄漏 |

## 11. W04.1 版本/事件/回执结构与状态规则落地（2026-12-28）

### 11.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 迁移 `1.10.4.1` | `migration/1.10.4/ddl/V1.10.4_1__delivery_revision.sql` 建 `delivery_revision`、`delivery_revision_file`、`delivery_decision`、`delivery_event`、`delivery_receipt`；唯一索引 5 个（`uk_org_milestone_revision`、`uk_attachment_id`、`uk_source_temp_id`、`uk_org_revision`、`uk_org_actor_command_request`）与普通索引 2 个（`idx_org_revision`、`idx_org_project_time`） |
| 领域对象 | `crm/delivery/domain` 新增 `DeliveryRevision`、`DeliveryRevisionFile`、`DeliveryDecision`、`DeliveryEvent`、`DeliveryReceipt`，走 `BaseMapper` 动态注入，不新增 XML |
| 常量与枚举 | `DeliveryEventAction`（10 个动作）、`DeliveryDecisionResult`（APPROVE/REJECT）、`DeliveryReceiptCommand`（SUBMIT_REVISION/ADD_DECISION）、`DeliveryMilestoneCommand`（SUBMIT/REJECT/APPROVE）；`DeliveryConstants` 增加 `REVISION_SUMMARY_MAX_LENGTH=1000`、`DECISION_REASON_MAX_LENGTH=500`、`REQUEST_ID_MIN/MAX_LENGTH=8/64` |
| 工作流规则 | `DeliveryWorkflowRules`：`transition` 状态迁移矩阵、`requireExpectedVersion`、`requireMilestoneEditable`、`resolveCriteriaSnapshot`（首次提交冻结、后续沿用）、`nextRevisionNo`、`requireArchivable`、`requireNotSelfReview`；统一抛带 400/403/409 与国际化键的业务异常 |
| 事件回补 | `DeliveryEventService`（REQUIRED 事务，与业务写同事务）：`recordProjectCreated`、`recordMilestoneCreated`、`recordMemberChanges`（按成员差异逐条写 `MEMBER_ADDED/MEMBER_REMOVED/MEMBER_ROLE_CHANGED`，`detail` 为 JSON）；`DeliveryProjectService#addProject/saveMembers` 与 `DeliveryMilestoneService#addMilestone` 已接入 |
| 新增文案 | 中英文各新增 `delivery.conflict.revision_changed`、`delivery.conflict.milestone_closed`、`delivery.conflict.milestones_pending`、`delivery.self_review.forbidden`；`DeliveryErrors.selfReviewForbidden()` |
| 表结构差异 | 见 §3.4：未建冗余 `idx_org_milestone`、未建可选 CHECK、不可变表保留四个审计列 |

### 11.2 验证记录

- 定向单测（工作流规则 + 事件服务 + 既有交付服务）：`DeliveryWorkflowRulesTest` 55 例（状态迁移矩阵 17 例、`expectedVersion` 5 例、首次提交冻结/后续沿用与缺失快照 10 例、版本序号 5 例、编辑限制 7 例、归档条件 9 例、空参数与自验禁止各 1 例）、`DeliveryEventServiceTest` 5 例、`DeliveryProjectServiceTest` 18 例、`DeliveryMilestoneServiceTest` 5 例 → 合计 `Tests run: 83, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 全量非集成单测：`Tests run: 2425, Failures: 0, Errors: 0, Skipped: 0`（较 W03.4 的 2365 增加 60 例，无回归），BUILD SUCCESS。
- 定向集成测试：`DeliveryProjectControllerTests` 11 例（新增 `writesProjectMemberAndMilestoneEventsInBusinessTransaction`）→ `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`（124.8s）；全新库 Flyway 应用到 `1.10.4.1`、八表与 7 个索引断言通过；事件用例覆盖项目创建/成员新增/角色变更/移除/里程碑创建事件字段与 JSON detail，并验证过期版本 409 与非法里程碑标题 400 均不写事件。
- 已有隔离库升级：8081 重启日志 `Successfully applied 1 migration to schema cordys-studio, now at version v1.10.4.1 (execution time 00:00.167s)`；表数 172 → 177；`delivery_event` 0 行；W01.3 客户与附件仍在。
- 未改动前端、未改动已发布迁移脚本；原版库 `cordys-crm` 未启动、未改动。

### 11.3 下一步（W04.2）

- 实现提交命令 `POST /delivery/revision/submit`：请求号与载荷校验、回执查询/同请求重放、项目行锁 → 权限 → 回执 → 状态校验 → `expectedVersion` 与 `revision_no` 条件更新、插入 `delivery_revision`、事件 `REVISION_SUBMITTED` 与 `delivery_receipt`（`SUBMIT_REVISION`）；附件接入前只用测试夹具，不开放无附件提交入口；先写服务层事务回滚测试。
- 附件临时上传/转正与独立附件绑定在 W04.3，Web 首次提交在 W04.4。

## 12. W04.2 提交命令、版本序号、条件更新与同请求重放（2026-12-29）

### 12.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 提交命令服务 | 新增 `DeliveryRevisionService#submitRevision`：参数与请求号校验 → 编程式事务（`READ_COMMITTED` + `REQUIRES_NEW`）内按「项目行锁 → 权限 → 查回执 → 里程碑行锁 → 状态与 `expectedVersion` → 可用验收人 → 条件更新 → 插入版本 → 绑定版本附件 → 写事件 → 写回执」执行，任一步失败整体回滚。W04.2 不提供 HTTP 入口（W04.4） |
| 载荷哈希 | 新增 `DeliveryPayloadHasher.submitHash`：按固定字段顺序 `command, projectId, milestoneId, revisionId, expectedVersion, result, normalizedText, tempFileIds` 以 `\n` 拼接后取 SHA-256 小写十六进制；`SUBMIT_REVISION` 的 `normalizedText` 放去首尾空白、`\r\n` 归一为 `\n` 的 `summary`，`revisionId`/`result` 留空；`tempFileIds` 去空、去重、排序后逗号连接。任一字段变化得到不同哈希（§3.9 `payload_hash`） |
| 回执与重放 | 新增 `ExtDeliveryReceiptMapper.selectByRequest`（`flushCache="true" useCache="false"`）；同键同载荷仅返回原版本不可变事实（`revisionId`/`milestoneId`/`revisionNo`/`submittedAt`、`replayed=true`，不返回状态/锁版本/附件），同键异载荷 409/101409；权限检查先于回执、回执查询先于里程碑状态校验；回执插入撞唯一键时回滚，再以新事务重查回执决定回放或拒绝，不在已失败事务内继续查询 |
| 权限与可用验收人 | 新增 `DeliveryAccessService#requireDelivererAccess`：项目非负责人/非成员 403 通用不可见，负责人/非 `DELIVERER` 成员 403 动作不允许，客户可读沿用上游规则；提交前要求至少一名可用验收人（`REVIEWER`、同组织、客户可读、非本次提交人，否则 409 `delivery.conflict.reviewer_unavailable`） |
| 状态与条件更新 | 沿用 `DeliveryWorkflowRules.transition/requireExpectedVersion/resolveCriteriaSnapshot/nextRevisionNo`；新增 `ExtDeliveryMilestoneMapper.submitRevision` 条件更新 `delivery_milestone`（`status='IN_REVIEW'`、`current_revision_id`、`revision_no+1`、`lock_version+1`，`WHERE status IN ('OPEN','CHANGES_REQUESTED') AND lock_version=? AND revision_no=?`），影响行数必须为 1，否则 409 `delivery.conflict.revision_changed` 整体回滚；首次提交标准去空白冻结，后续版本沿用上一版本冻结快照 |
| 版本/事件/回执写入 | `delivery_revision` 写入规范化 `summary`、`criteria_snapshot`、提交人与提交时间；`DeliveryEventService#recordRevisionSubmitted` 写 `REVISION_SUBMITTED`（`before/after` 里程碑状态、`revision_id`、`request_id`）；`delivery_receipt` 写 `command=SUBMIT_REVISION`、`payload_hash`、`result_ref=revisionId` |
| 附件绑定端口 | 新增 `DeliveryRevisionFileBinder` 接口与 `BindCommand`（组织/项目/里程碑/版本/请求号/操作人/临时文件ID/提交时间）；W04.2 生产上下文不注册实现，`submitRevision` 进事务前抛 400 `delivery.file.unavailable`（fail-closed，不开放无附件提交入口）；集成测试注册 `FixtureRevisionFileBinder` 直接写 `delivery_revision_file`，并支持写入后抛错验证整体回滚。W04.3 提供生产实现 |
| 错误码与文案 | `CrmHttpResultCode` 新增 `REQUEST_CONFLICT(101409, "http_result_request_conflict")`（`101409 % 1000 = 409` 复用现有异常处理器）；`DeliveryErrors` 新增 `requestConflict()`/`notFound()`；中英文新增 `delivery.request.reused`、`delivery.file.unavailable`、`delivery.conflict.reviewer_unavailable`、`delivery.not_found` 及提交说明/文件/请求号参数校验文案 |
| 查询 Mapper | 新增 `ExtDeliveryMilestoneMapper.selectProjectId/selectForUpdate/submitRevision`、`ExtDeliveryReceiptMapper.selectByRequest`，`ExtDeliveryMemberMapper.selectRole` 供提交权限判定 |

### 12.2 验证记录

- 定向单测：`DeliveryPayloadHasherTest` 12 例（已知向量、固定字段顺序、summary 归一、临时文件排序去重与字段敏感度）、`DeliveryRevisionServiceTest` 23 例（参数校验、读写顺序、事务隔离级别、回放/冲突、权限先于回执、状态与版本冲突、重交冻结标准、验收人校验、唯一键冲突新事务分支、边界值）、`DeliveryEventServiceTest` 6 例 → 合计 `Tests run: 41, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 全量非集成单测：`Tests run: 2461, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（较 W04.1 的 2425 增加 36 例，无回归）。
- 定向集成测试（Docker Desktop 29.8.2，`mysql:8.0.46` + `redis:8.10.3-alpine`）：`DeliveryRevisionSubmitIntegrationTests` 7 例 → `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`（93.1s）。覆盖首次提交落库与回放、同键异载荷 101409、撤权后 403、负责人/验收人/非成员拒绝、夹具退回后重交 V2 沿用冻结标准（V1 文件保留）、文件绑定写入后失败整体回滚且同请求重试成功、缺可用验收人/过期 `expectedVersion` 无写入、同键并发提交仅一条版本/事件/回执且一次 fresh 一次 replay。
- 测试上下文说明：W04.2 不开放 HTTP 提交入口，集成测试直接调用服务层；测试线程通过 Shiro `Subject` + `SessionUser` 与 `OrganizationContext` 提供与真实请求一致的权限上下文并在 `finally` 清理，并发线程各自绑定。
- 未新增迁移脚本、未改动已发布迁移脚本；未改动前端；隔离库 `cordys-studio` 与 8081 后端保持 W04.1 状态（`1.10.4.1`，W04.2 无迁移）；原版 `cordys-crm` 库未启动、未改动。

### 12.3 下一步（W04.3）

- 临时文件上传/转正与正式绑定：实现 `DeliveryRevisionFileBinder` 生产实现（复用 `AttachmentService.appendTemp`、`sys_attachment.resource_id=revisionId` 等既有附件机制）与独立附件绑定/权限分支；在此之前不开放无附件提交入口。
- Web 首次提交与 HTTP `POST /delivery/revision/submit` 在 W04.4 开放；退回/通过命令（`ADD_DECISION`）与验收回执在 W05.1 沿用同一回执表与载荷哈希方案。

## 13. W04.3 临时文件校验、正式附件绑定与独立附件权限分支（2026-12-31）

### 13.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 提交前临时文件校验 | 新增 `DeliveryRevisionFileValidator`：在提交命令事务锁前校验，空清单 400 `delivery.param.files_required`；临时文件 ID 已存在于 `sys_attachment` → 400 `delivery.file.already_used`；Redis 归属键 `attachment:temp:owner:{tempId}` 缺失或过期 → 400 `delivery.file.expired`；归属非 `orgId:userId` → 403 `delivery.file.forbidden`；临时目录文件缺失 → 400 `delivery.file.expired`；扩展名仅 PDF/PNG（小写归一）且文件头必须匹配 `%PDF-` / PNG 8 字节魔数，空文件或伪造文件头 → 400 `delivery.file.invalid`；单文件 >20MB → 400 `delivery.file.too_large`，单版本合计 >40MB → 400 `delivery.files.total_too_large`；通过后计算原始文件名、字节大小与 SHA-256 写入 `ValidatedFile`。`requireUnused` 在事务内、回执未命中后再次检查 `sys_attachment` 与 `delivery_revision_file.source_temp_id`，已使用 → 400 `delivery.file.already_used`，防止不同请求复用同一临时文件 |
| 提交命令接入 | `DeliveryRevisionService#submitRevision` 在锁前执行校验并暂存失败原因；进入 `READ_COMMITTED` + `REQUIRES_NEW` 事务后仍先完成项目锁 → 权限 → 回执判定：同键同载荷回放优先于临时文件失效/已使用，同键异载荷仍 409/101409；新请求才抛出锁前校验错误或 `requireUnused` 失败，失败不锁里程碑、不写版本/事件/回执。`BindCommand` 扩展携带 `List<ValidatedFile>`（保留 8 参兼容构造）；`DeliveryRevisionFileBinderImpl` 校验校验结果与临时文件 ID 数量/顺序一致后，调用 `appendTemp` 并按序写 `delivery_revision_file`（`attachment_id` 取 `appendTemp` 返回的新正式附件 ID），`DataIntegrityViolationException` 统一转 400 `delivery.file.already_used` 由调用方事务整体回滚 |
| 正式附件绑定生产实现 | 新增 `DeliveryRevisionFileBinderImpl`（`@Service`）：复用 `AttachmentService.appendTemp(new UploadTransferRequest(orgId, revisionId, operatorId, tempFileIds))` 将临时文件转存为独立正式附件（`sys_attachment.resource_id = revisionId`、`organization_id`、`name` 为原始上传名、`size`、`storage=LOCAL`、审计列），不调用 `processTemp`，不暴露任何删除/清理方法；随后逐条插入 `delivery_revision_file`（`revision_id/attachment_id/source_temp_id/file_name/size/sha256/organization_id` 与审计列）；`DeliveryRevisionFileBinder` 生产端口由此接入（`@Autowired(required=false)` 不再为空） |
| 独立附件权限分支 | 新增 `DeliveryAttachmentPermissionService`：`isRevisionResource(resourceId)` 判断 `sys_attachment.resource_id` 是否指向 `delivery_revision.id`；`checkRevisionReadPermission(revisionId, orgId, userId)` 要求附件/版本/里程碑/项目同组织，当前用户为项目负责人（`delivery_project.owner_id`）或项目成员（`delivery_member` 存在记录，含交付成员/验收人），且当前客户可读（`DeliveryAccessService.requireReadableCustomer`）；任一缺失、跨组织、已撤销成员、非成员、客户不可读或未知资源统一 403 `delivery.resource.invisible`。`rejectRevisionWrite()` 统一返回 403 `delivery.file.immutable` |
| 附件服务写保护 | `AttachmentPermissionService#checkPermission` 识别交付版本资源：`checkReadPermission`（预览/下载）只走上述读取分支；`checkPermission`（删除等写路径）先调用 `rejectRevisionWrite()` 恒拒绝。`AttachmentService` 新增 `getTemporaryOwner(tempFileId)`；`deleteForResourceCleanup`、`processTemp`（普通字段保存转存目标为 `revisionId` 时）、`batchCopyOfIdMap` 对涉及交付版本资源的行为一律 403 `delivery.file.immutable`；`delete` 经权限分支同样拒绝。普通附件与临时文件路径保持原行为 |
| 常量/哈希/文案 | `DeliveryConstants` 新增 `MAX_FILE_SIZE_BYTES=20MB`、`MAX_TOTAL_FILE_SIZE_BYTES=40MB`；`DeliveryPayloadHasher` 新增 `sha256Hex(byte[])` 供文件内容哈希（与字符串重载一致）；中英文新增 `delivery.file.expired`、`delivery.file.forbidden`、`delivery.file.invalid`、`delivery.file.too_large`、`delivery.files.total_too_large`、`delivery.file.already_used`、`delivery.file.immutable` 7 个文案键 |
| 测试 | 单测新增 `DeliveryRevisionFileValidatorTest`（15）、`DeliveryRevisionFileBinderImplTest`（6）、`DeliveryAttachmentPermissionServiceTest`（10）；更新 `DeliveryRevisionServiceTest`（23→28）、`AttachmentPermissionServiceTest`（33→36）、`AttachmentServiceTest`（42→47）、`DeliveryPayloadHasherTest`（12→13）；集成测试 `DeliveryRevisionSubmitIntegrationTests` 由 7 例扩为 11 例，全部改为真实 `POST /attachment/upload/temp` 上传 + 生产 `DeliveryRevisionFileBinderImpl` 绑定，`FixtureRevisionFileBinder` 改为 `@Primary` 委托包装层仅用于注入绑定后故障验证事务回滚 |

### 13.2 验证记录

- 定向单测：`-Dtest=DeliveryRevisionFileValidatorTest,DeliveryRevisionFileBinderImplTest,DeliveryAttachmentPermissionServiceTest,AttachmentPermissionServiceTest,AttachmentServiceTest,DeliveryRevisionServiceTest,DeliveryPayloadHasherTest` → `Tests run: 155, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 全量非集成单测：`Tests run: 2506, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（较 W04.2 的 2461 增加 45 例，无回归）。
- 定向集成测试（Docker Desktop 29.8.2，`mysql:8.0.46` + `redis:8.10.3-alpine`，真实本地文件仓库）：`DeliveryRevisionSubmitIntegrationTests` 11 例 → `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`（106.2s）。覆盖：真实 PDF/PNG 临时上传→转正→版本文件与 `sys_attachment` 落库（`resource_id=revisionId`、文件名/大小/类型/SHA-256 一致）；同键同载荷回放在临时归属过期后仍成功；非法文件内容/未上传/过期/他人临时文件拒绝且无部分成功；已转正附件 ID、已消费临时文件、超过 5 个文件拒绝且无部分成功；负责人/交付成员/验收人可预览下载且内容与原件一致，非成员/撤销成员/客户不可读成员/未知附件/跨组织均 403；已提交版本附件经 `delete`/`deleteForResourceCleanup`/`processTemp`/`batchCopyOfIdMap` 均 403 `delivery.file.immutable` 且记录与文件不变；绑定写入后抛错时版本、`sys_attachment`、`delivery_revision_file`、事件、回执与里程碑条件更新全部回滚，同请求重试成功；重交 V2 冻结标准沿用且 V1 文件保留；缺可用验收人/过期 `expectedVersion` 无写入；同键并发提交仅一条版本/事件/回执且一次 fresh 一次 replay。
- 测试修复记录：临时 mock `IDGenerator` 可能把无 Spring 上下文下首次类加载的 `DEFAULT_UID_GENERATOR` 固化为 null 并污染同 JVM 依赖真实 ID 生成的测试，新增测试辅助 `IdGeneratorTestInitializer` 在静态 mock 前初始化可用生成器；预览接口受 Shiro `F_A_TOKEN` Cookie 过滤器保护，集成测试按 `FileAccessTokenUtils.generateToken(sessionId)` 构造 Cookie 后验证业务权限。
- 未新增迁移脚本、未改动已发布迁移脚本；未改动前端；隔离库 `cordys-studio` 与 8081 后端保持 `1.10.4.1` 状态；原版 `cordys-crm` 库未启动、未改动。

### 13.3 下一步（W04.4）

- 开放 HTTP `POST /delivery/revision/submit`（请求 DTO 校验、权限、临时文件上传与错误分层映射）与 Web 首次提交抽屉（临时上传、文件清单、失败重试与同请求号重放）。
- 退回/通过命令（`ADD_DECISION`）与验收回执在 W05.1 沿用同一回执表、载荷哈希与附件不可变规则。

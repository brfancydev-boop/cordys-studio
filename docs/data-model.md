# 数据模型（W03.1 初始版）

> 范围：本文件随 W03.1 起持续维护。W03.1 落地 **项目、成员、里程碑** 三张表与 `DELIVERY:*` 权限标识；W04.1 再按 [requirements.md](./requirements.md) §6.1 增补版本、版本附件、决定、事件、回执五张表。所有表定义以 `backend/crm/src/main/resources/migration/` 下的 Flyway 脚本为准。

## 1. 迁移序号核对（W03.1 开工前）

| 核对项 | 结果 |
| --- | --- |
| 仓库迁移目录 | 仅 `backend/crm/src/main/resources/migration`；最新目录 `1.10.2`，最新脚本 `1.10.2/dml/V1.10.2_2_1__data.sql` |
| 已有样例库 `cordys-studio` | `cordys_crm_version` 最新 `1.10.2.2.1`，无 `1.10.3`；无 `delivery_*` 表 |
| 原版库 `cordys-crm` | 最新 `1.10.2.2.1`，无 `1.10.3`（本阶段不启动该库后端、不改该库） |
| 目录/代码中的 `1.10.3` | 未发现占用 |
| 结论 | 选用未占用序号 **`1.10.3`**：`1.10.3.1`（DDL）、`1.10.3.2`（权限 DML）；后续 W04.1 从 `1.10.4` 起 |

命名沿用 Flyway 默认版本解析（下划线作为版本分段）：`V1.10.3_1__delivery_init.sql` → `1.10.3.1`，`V1.10.3_2__delivery_permission.sql` → `1.10.3.2`。**未修改任何已发布脚本**；两库均未出现过 `1.10.2` 之后的版本号。

## 2. 新增迁移文件

| 文件 | Flyway 版本 | 内容 |
| --- | --- | --- |
| `backend/crm/src/main/resources/migration/1.10.3/ddl/V1.10.3_1__delivery_init.sql` | `1.10.3.1` | `delivery_project`、`delivery_member`、`delivery_milestone` |
| `backend/crm/src/main/resources/migration/1.10.3/dml/V1.10.3_2__delivery_permission.sql` | `1.10.3.2` | 内置角色 `org_admin`、`sales_manager`、`sales_staff` 各授予 5 个 `DELIVERY:*` 权限位（共 15 行） |

## 3. 表定义（W03.1）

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
| `current_revision_id` | VARCHAR(32) | NULL | 当前待审版本 ID；W03 阶段恒为 NULL，W04.1 建 `delivery_revision` 后写入 |
| `accepted_revision_id` | VARCHAR(32) | NULL | 已通过版本 ID；同上，仅通过时写入 |
| `revision_no` | INT | NOT NULL DEFAULT 0 | 已生成的最高版本序号（对外展示 V1、V2…；`OPEN` 时为 0） |
| `lock_version` | INT | NOT NULL DEFAULT 0 | 并发锁版本；提交/退回/通过各 +1 |
| `organization_id` | VARCHAR(32) | NOT NULL | 组织 ID |
| `create_time` / `update_time` | BIGINT | NOT NULL | 创建 / 更新时间 |
| `create_user` / `update_user` | VARCHAR(32) | NOT NULL | 创建 / 更新人 |

索引：`idx_org_project_status(organization_id, project_id, status)`（按项目列里程碑、统计已通过数、归档前检查是否存在未通过里程碑）。

> `current_revision_id` / `accepted_revision_id` 在 W03.1 先建为可空列（无物理外键），避免 W04.1 再 `ALTER TABLE`；在版本表落地前，服务层不得写入非空值。

### 3.4 与 `requirements.md` §6.1 的差异

| 项 | 设计稿 | 实现 | 原因 |
| --- | --- | --- | --- |
| `delivery_member.idx_org_project` | 列出 | 未建 | `uk_org_project_user` 的最左前缀 `(organization_id, project_id)` 已覆盖按项目查询，避免冗余索引 |
| `delivery_milestone.idx_org_project` | 列出 | 未建 | `idx_org_project_status` 的最左前缀 `(organization_id, project_id)` 已覆盖 |
| 表范围 | 8 张 | 本阶段 3 张 | 按执行手册：W03.1 只建项目/成员/里程碑，版本/附件/决定/事件/回执在 W04.1 建 |

`requirements.md` §6.1 对应两行已同步注明。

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

## 5. 升级验证结果（2026-12-25）

| 场景 | 过程 | 结果 |
| --- | --- | --- |
| 已有样例库 `cordys-studio`（含 W01.3 客户与普通附件） | 重新构建 `app-main.jar` 后以 `D:/cordys-studio-data/conf/cordys-crm.properties` 启动（8081） | Flyway 自动应用 `1.10.3.1 delivery init`、`1.10.3.2 delivery permission`（0.121s）；表数 169 → **172**；`delivery_project/member/milestone` 及索引存在；三个内置角色各 5 条 `DELIVERY:*`；原客户「青禾摄影工作室（W01.3 模拟客户）」与附件 `536482827345076225`（92 字节，SHA-256 `8204a1f3…`）读写正常 |
| 全新空库 `cordys-studio-empty-w031`（临时验证库，验证后已删除） | 建 utf8mb4 空库，以临时配置在 `--server.port=8082` 启动新 jar | Flyway 从空库应用 **171 个迁移**，完成于 `1.10.3.2`（8.629s）；表数 **172**；3 个内置角色各 5 条 `DELIVERY:*`；服务正常监听 8082；验证后停止进程并删除临时库与临时配置（保留日志 `D:/cordys-studio-data/logs/backend-empty-w031.log`） |
| 原版库 `cordys-crm` | 本阶段未启动、未迁移 | 保持 `1.10.2.2.1`，未被改动 |
| 权限接口 | `GET /role/permission/setting` 与 `GET /role/get/org_admin`（admin 登录，直连 8081） | 权限定义 14 个一级组，新增「项目交付」组及 5 个中文权限名；`org_admin` 的 `DELIVERY` 组 `enable=true`、5 个权限均为 `enable=true` |

## 6. 后续约束（给 W03.2 / W04.1）

1. W03.2 服务层写 `delivery_project` / `delivery_member` / `delivery_milestone` 时必须显式写 `organization_id` 与四个审计字段；`id` 用 `IDGenerator.nextStr()`。
2. 里程碑创建时 `status='OPEN'`、`revision_no=0`、`lock_version=0`、`current_revision_id`/`accepted_revision_id` 为 `NULL`；提交前不可写版本列。
3. 成员全量替换在项目行锁（`delivery_project` `SELECT … FOR UPDATE`）内完成，`lock_version` 条件更新；`uk_org_project_user` 兜底。
4. W04.1 新建 `delivery_revision` 等 5 张表时使用下一未占用序号 `1.10.4`；届时以 `current_revision_id`/`accepted_revision_id` 关联版本，不补物理外键。
5. 权限位变更只影响角色配置；不要在前端用 `DELIVERY:*` 代替项目角色判断，最终判权统一在 `DeliveryAccessService`。

## 7. W03.2 服务层落地约定（2026-12-28）

| 项 | 落地方式 |
| --- | --- |
| 项目创建 | `DeliveryProjectService.addProject`：`owner_id`/组织/审计列只取会话；名称 `trim` 后 1–100；客户同组织且经上游 `CUSTOMER_MANAGEMENT_READ` 校验可读、非公海（`in_shared_pool`）；写 `delivery_project` 一行，`status=ACTIVE`、`lock_version=0` |
| 按客户分页 | `ExtDeliveryProjectMapper.pageProjects`：`WHERE organization_id=? AND customer_id=? AND (owner_id=? OR EXISTS member)`；`keyword` 对 `name` 模糊；排序 `update_time DESC, id DESC`；`milestoneTotal/acceptedCount` 相关子查询计数；负责人名经 `UserQueryService.getUserNameMap` 批量补齐；空结果 `total=0` |
| 成员全量替换 | `DeliveryProjectService.saveMembers`：锁项目行 → 可见性/客户可读/负责人 → ACTIVE → `expectedVersion == lock_version` → 成员校验（仅 `DELIVERER/REVIEWER`、同组织、客户可读、无重复、不含负责人、有待审里程碑须留 `REVIEWER`）→ `increaseLockVersion` 条件更新（必须 1 行）→ `deleteByProject` + `batchInsert` 新清单 |
| 里程碑新增 | `DeliveryMilestoneService.addMilestone`：锁项目行 → 可见性/客户可读/负责人 → ACTIVE → 插入 `status=OPEN`、`revision_no=0`、`lock_version=0`、版本 ID 列为空；不改项目 `lock_version` |
| 错误分层 | 参数 `400/100400`（`delivery.param.*`）；不可见/角色不允许 `403/100403`（`delivery.resource.invisible` / `delivery.action.forbidden` / `delivery.customer.in_pool`）；状态或版本冲突 `409/100409`（`delivery.conflict.project_closed` / `delivery.conflict.version_stale`）；具体文案在 `messageDetail` |
| 暂缓项 | `delivery_event` 在 W04.1 建表后补写 `PROJECT_CREATED`、`MEMBER_*`、`MILESTONE_CREATED` 事件；`delivery_receipt`、`REQUEST_CONFLICT(101409)` 留待 W05；目标成员的审批状态逐人校验留待 W07 复查 |

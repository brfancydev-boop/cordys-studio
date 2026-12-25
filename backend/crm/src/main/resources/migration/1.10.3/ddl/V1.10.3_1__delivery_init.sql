-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

-- 交付模块 W03.1：项目、成员、里程碑三张固定表。
-- 沿用上游约定：VARCHAR(32) 主键、organization_id 隔离、毫秒时间戳、create_user/update_user 审计字段；不建物理外键。
CREATE TABLE delivery_project
(
    `id`              VARCHAR(32)  NOT NULL COMMENT 'ID',
    `customer_id`     VARCHAR(32)  NOT NULL COMMENT '客户ID',
    `name`            VARCHAR(100) NOT NULL COMMENT '项目名称',
    `owner_id`        VARCHAR(32)  NOT NULL COMMENT '负责人ID（项目唯一负责人）',
    `status`          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '项目状态（ACTIVE/ARCHIVED）',
    `lock_version`    INT          NOT NULL DEFAULT 0 COMMENT '并发锁版本',
    `organization_id` VARCHAR(32)  NOT NULL COMMENT '组织ID',
    `create_time`     BIGINT       NOT NULL COMMENT '创建时间',
    `update_time`     BIGINT       NOT NULL COMMENT '更新时间',
    `create_user`     VARCHAR(32)  NOT NULL COMMENT '创建人',
    `update_user`     VARCHAR(32)  NOT NULL COMMENT '更新人',
    PRIMARY KEY (id)
) COMMENT = '交付项目'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_org_customer ON delivery_project (organization_id, customer_id, update_time, id);
CREATE INDEX idx_org_owner ON delivery_project (organization_id, owner_id);

CREATE TABLE delivery_member
(
    `id`              VARCHAR(32) NOT NULL COMMENT 'ID',
    `project_id`      VARCHAR(32) NOT NULL COMMENT '项目ID',
    `user_id`         VARCHAR(32) NOT NULL COMMENT '用户ID',
    `role`            VARCHAR(20) NOT NULL COMMENT '项目角色（DELIVERER/REVIEWER）',
    `organization_id` VARCHAR(32) NOT NULL COMMENT '组织ID',
    `create_time`     BIGINT      NOT NULL COMMENT '创建时间',
    `update_time`     BIGINT      NOT NULL COMMENT '更新时间',
    `create_user`     VARCHAR(32) NOT NULL COMMENT '创建人',
    `update_user`     VARCHAR(32) NOT NULL COMMENT '更新人',
    PRIMARY KEY (id),
    UNIQUE KEY uk_org_project_user (organization_id, project_id, user_id)
) COMMENT = '交付项目成员（负责人不在此表，同一用户同一项目仅一行）'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

CREATE TABLE delivery_milestone
(
    `id`                   VARCHAR(32)  NOT NULL COMMENT 'ID',
    `project_id`           VARCHAR(32)  NOT NULL COMMENT '项目ID',
    `title`                VARCHAR(100) NOT NULL COMMENT '里程碑标题',
    `criteria`             TEXT         NOT NULL COMMENT '验收标准（首次提交时冻结到版本快照）',
    `status`               VARCHAR(30)  NOT NULL DEFAULT 'OPEN' COMMENT '里程碑状态（OPEN/IN_REVIEW/CHANGES_REQUESTED/ACCEPTED）',
    `current_revision_id`  VARCHAR(32)           DEFAULT NULL COMMENT '当前待审版本ID（W04 接入版本表后写入）',
    `accepted_revision_id` VARCHAR(32)           DEFAULT NULL COMMENT '已通过版本ID（W04 接入版本表后写入）',
    `revision_no`          INT          NOT NULL DEFAULT 0 COMMENT '已生成的最高版本序号',
    `lock_version`         INT          NOT NULL DEFAULT 0 COMMENT '并发锁版本',
    `organization_id`      VARCHAR(32)  NOT NULL COMMENT '组织ID',
    `create_time`          BIGINT       NOT NULL COMMENT '创建时间',
    `update_time`          BIGINT       NOT NULL COMMENT '更新时间',
    `create_user`          VARCHAR(32)  NOT NULL COMMENT '创建人',
    `update_user`          VARCHAR(32)  NOT NULL COMMENT '更新人',
    PRIMARY KEY (id)
) COMMENT = '交付里程碑'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_org_project_status ON delivery_milestone (organization_id, project_id, status);

-- set innodb lock wait timeout to default
SET SESSION innodb_lock_wait_timeout = DEFAULT;

-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

-- 交付模块 W04.1：版本、版本附件、决定、事件、请求回执五张表。
-- 沿用上游约定：VARCHAR(32) 主键、organization_id 隔离、毫秒时间戳、create_user/update_user 审计字段；不建物理外键。
-- 版本与决定为不可变事实记录，服务层不提供更新/删除接口；版本序号、每版一决、临时文件不复用与回执幂等由唯一索引兜底。
CREATE TABLE delivery_revision
(
    `id`                VARCHAR(32)   NOT NULL COMMENT 'ID',
    `milestone_id`      VARCHAR(32)   NOT NULL COMMENT '里程碑ID',
    `revision_no`       INT           NOT NULL COMMENT '版本序号（V1、V2…）',
    `summary`           VARCHAR(1000) NOT NULL COMMENT '提交说明',
    `criteria_snapshot` TEXT          NOT NULL COMMENT '首次提交冻结的验收标准快照',
    `submitted_by`      VARCHAR(32)   NOT NULL COMMENT '提交人ID',
    `submitted_at`      BIGINT        NOT NULL COMMENT '提交时间（毫秒时间戳）',
    `organization_id`   VARCHAR(32)   NOT NULL COMMENT '组织ID',
    `create_time`       BIGINT        NOT NULL COMMENT '创建时间',
    `update_time`       BIGINT        NOT NULL COMMENT '更新时间',
    `create_user`       VARCHAR(32)   NOT NULL COMMENT '创建人',
    `update_user`       VARCHAR(32)   NOT NULL COMMENT '更新人',
    PRIMARY KEY (id),
    UNIQUE KEY uk_org_milestone_revision (organization_id, milestone_id, revision_no)
) COMMENT = '交付版本（提交后不可更新，每版附件与决定独立）'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

CREATE TABLE delivery_revision_file
(
    `id`              VARCHAR(32)  NOT NULL COMMENT 'ID',
    `revision_id`     VARCHAR(32)  NOT NULL COMMENT '版本ID',
    `attachment_id`   VARCHAR(32)  NOT NULL COMMENT '正式附件ID（sys_attachment.id）',
    `source_temp_id`  VARCHAR(32)  NOT NULL COMMENT '来源临时文件ID（防止跨版本复用）',
    `file_name`       VARCHAR(255) NOT NULL COMMENT '文件名',
    `size`            BIGINT       NOT NULL COMMENT '文件大小（字节）',
    `sha256`          CHAR(64)     NOT NULL COMMENT '文件SHA-256（内容核对与残留对账）',
    `organization_id` VARCHAR(32)  NOT NULL COMMENT '组织ID',
    `create_time`     BIGINT       NOT NULL COMMENT '创建时间',
    `update_time`     BIGINT       NOT NULL COMMENT '更新时间',
    `create_user`     VARCHAR(32)  NOT NULL COMMENT '创建人',
    `update_user`     VARCHAR(32)  NOT NULL COMMENT '更新人',
    PRIMARY KEY (id),
    UNIQUE KEY uk_attachment_id (attachment_id),
    UNIQUE KEY uk_source_temp_id (source_temp_id),
    KEY idx_org_revision (organization_id, revision_id)
) COMMENT = '交付版本附件（独立附件资源，创建后不可修改/删除/重挂）'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

CREATE TABLE delivery_decision
(
    `id`              VARCHAR(32)  NOT NULL COMMENT 'ID',
    `revision_id`     VARCHAR(32)  NOT NULL COMMENT '版本ID',
    `result`          VARCHAR(20)  NOT NULL COMMENT '验收结果（APPROVE/REJECT）',
    `reason`          VARCHAR(500) DEFAULT NULL COMMENT '退回原因（REJECT 必填）或通过备注',
    `reviewer_id`     VARCHAR(32)  NOT NULL COMMENT '验收人ID',
    `decided_at`      BIGINT       NOT NULL COMMENT '决定时间（毫秒时间戳）',
    `organization_id` VARCHAR(32)  NOT NULL COMMENT '组织ID',
    `create_time`     BIGINT       NOT NULL COMMENT '创建时间',
    `update_time`     BIGINT       NOT NULL COMMENT '更新时间',
    `create_user`     VARCHAR(32)  NOT NULL COMMENT '创建人',
    `update_user`     VARCHAR(32)  NOT NULL COMMENT '更新人',
    PRIMARY KEY (id),
    UNIQUE KEY uk_org_revision (organization_id, revision_id)
) COMMENT = '交付验收决定（每版最多一个决定，写入即事实，不可改判）'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

CREATE TABLE delivery_event
(
    `id`              VARCHAR(32)  NOT NULL COMMENT 'ID',
    `project_id`      VARCHAR(32)  NOT NULL COMMENT '项目ID',
    `milestone_id`    VARCHAR(32)  DEFAULT NULL COMMENT '里程碑ID',
    `revision_id`     VARCHAR(32)  DEFAULT NULL COMMENT '版本ID',
    `actor_id`        VARCHAR(32)  NOT NULL COMMENT '操作人ID',
    `action`          VARCHAR(40)  NOT NULL COMMENT '事件动作（PROJECT_CREATED/MEMBER_*/MILESTONE_*/REVISION_SUBMITTED/DECISION_*/PROJECT_ARCHIVED）',
    `before_state`    VARCHAR(30)  DEFAULT NULL COMMENT '变更前状态（项目或里程碑状态）',
    `after_state`     VARCHAR(30)  DEFAULT NULL COMMENT '变更后状态（项目或里程碑状态）',
    `request_id`      VARCHAR(64)  DEFAULT NULL COMMENT '客户端请求号（提交/验收命令填写）',
    `detail`          TEXT         DEFAULT NULL COMMENT 'JSON 摘要（如成员变更前后角色）',
    `organization_id` VARCHAR(32)  NOT NULL COMMENT '组织ID',
    `create_time`     BIGINT       NOT NULL COMMENT '创建时间',
    `update_time`     BIGINT       NOT NULL COMMENT '更新时间',
    `create_user`     VARCHAR(32)  NOT NULL COMMENT '创建人',
    `update_user`     VARCHAR(32)  NOT NULL COMMENT '更新人',
    PRIMARY KEY (id),
    KEY idx_org_project_time (organization_id, project_id, create_time, id)
) COMMENT = '交付事件时间线（成功事件与业务写同事务提交）'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

CREATE TABLE delivery_receipt
(
    `id`              VARCHAR(32) NOT NULL COMMENT 'ID',
    `actor_id`        VARCHAR(32) NOT NULL COMMENT '操作人ID',
    `command`         VARCHAR(30) NOT NULL COMMENT '命令（SUBMIT_REVISION/ADD_DECISION）',
    `request_id`      VARCHAR(64) NOT NULL COMMENT '客户端请求号',
    `payload_hash`    CHAR(64)    NOT NULL COMMENT '规范化载荷SHA-256',
    `result_ref`      VARCHAR(32) NOT NULL COMMENT '结果引用（提交=版本ID，验收=决定ID）',
    `organization_id` VARCHAR(32) NOT NULL COMMENT '组织ID',
    `create_time`     BIGINT      NOT NULL COMMENT '创建时间',
    `update_time`     BIGINT      NOT NULL COMMENT '更新时间',
    `create_user`     VARCHAR(32) NOT NULL COMMENT '创建人',
    `update_user`     VARCHAR(32) NOT NULL COMMENT '更新人',
    PRIMARY KEY (id),
    UNIQUE KEY uk_org_actor_command_request (organization_id, actor_id, command, request_id)
) COMMENT = '交付请求回执（同请求重放与请求号复用判定）'
    ENGINE = InnoDB
    DEFAULT CHARSET = utf8mb4
    COLLATE = utf8mb4_general_ci;

-- set innodb lock wait timeout to default
SET SESSION innodb_lock_wait_timeout = DEFAULT;

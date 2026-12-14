-- ============================================================
-- 增量迁移：「成为桌游设计者」功能
-- 日期：2026-12-14
-- 适用：已有 boardgame_online 库；全新安装在本库执行本文件即可
-- 使用：mysql -u root -p boardgame_online < 2026-12-14-designer-role.sql
-- 幂等：可重复执行。角色以 role_key='designer' 定位；业务表用 CREATE TABLE IF NOT EXISTS，
--       已存在的表再用 information_schema 逐列补齐，旧库重复执行本文件即可修好缺列 500。
-- 注意：不要重跑 2026-11-24-role-update.sql —— 它会 DELETE sys_user_role 后按
--       common/superadmin 重建，会清掉已授予的 designer 角色。本脚本应最后执行。
-- 设计口径：
--   1. designer 是附加身份：用户同时保留 common，绝不替换（保住普通用户权限）。
--   2. 角色不可由用户提交字段决定，只能在申请审核通过时由服务端 insertUserAuth 授予。
--   3. 所有业务表带 del_flag 逻辑删除；主键 bigint 雪花 ID（固定段位见各表注释）。
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 1. 新增「桌游设计者」角色（不存在才插入，固定雪花 ID 段 1761300000000000100 起）
--    data_scope='5' 仅本人；不分配菜单：本平台前端为独立 SPA，路由守卫按角色名自行判定。
-- ------------------------------------------------------------
SET @designer_role_id = (SELECT role_id FROM sys_role WHERE role_key = 'designer' AND del_flag = '0' LIMIT 1);
INSERT INTO sys_role
    (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly,
     dept_check_strictly, status, del_flag, create_dept, create_by, create_time,
     update_by, update_time, remark)
SELECT 1761300000000000100, '桌游设计者', 'designer', 3, '5', 1, 1, '0', '0',
       1761000000000000103, 1761100000000000001, NOW(), NULL, NULL, 'DiceGo 平台桌游设计者（可进入设计工作台、投稿作品）'
WHERE @designer_role_id IS NULL;
SET @designer_role_id = (SELECT role_id FROM sys_role WHERE role_key = 'designer' AND del_flag = '0' LIMIT 1);

-- ------------------------------------------------------------
-- 2. 设计者申请表：每个用户一条当前有效申请，user_id 唯一（重复申请走 UPDATE）
--    status: PENDING 待审核 / APPROVED 通过 / REJECTED 拒绝
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `designer_apply` (
    `id`          bigint       NOT NULL COMMENT '主键（雪花 ID）',
    `user_id`     bigint       NOT NULL COMMENT '申请人 user_id',
    `user_name`   varchar(64)  DEFAULT NULL COMMENT '申请人账号（冗余，便于审核列表展示）',
    `nick_name`   varchar(64)  DEFAULT NULL COMMENT '申请人昵称（冗余）',
    `reason`      varchar(1000) NOT NULL COMMENT '申请理由',
    `status`      char(8)      NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/APPROVED/REJECTED',
    `review_note` varchar(500) DEFAULT NULL COMMENT '审核意见（拒绝原因）',
    `review_by`   bigint       DEFAULT NULL COMMENT '审核人 user_id',
    `review_time` datetime     DEFAULT NULL COMMENT '审核时间',
    `del_flag`    char(1)      NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 1删除，与全局@TableLogic一致）',
    `create_time` datetime     DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_designer_apply_user` (`user_id`, `del_flag`),
    KEY `idx_designer_apply_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='桌游设计者申请表';

-- ------------------------------------------------------------
-- 3. 云端草稿表：设计者工作台草稿（替代原内存草案「刷新即走」）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `designer_draft` (
    `id`          bigint       NOT NULL COMMENT '主键（雪花 ID）',
    `user_id`     bigint       NOT NULL COMMENT '所属设计者 user_id',
    `name`        varchar(100) NOT NULL COMMENT '草稿名称',
    `game_text`   text         DEFAULT NULL COMMENT '游戏文档文本（YAML）',
    `config_text` text         DEFAULT NULL COMMENT '模拟配置文本',
    `del_flag`    char(1)      NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 1删除，与全局@TableLogic一致）',
    `create_dept` bigint       DEFAULT NULL COMMENT '创建部门（BaseEntity 自动填充）',
    `create_by`   bigint       DEFAULT NULL COMMENT '创建人（BaseEntity 自动填充）',
    `create_time` datetime     DEFAULT NULL COMMENT '创建时间',
    `update_by`   bigint       DEFAULT NULL COMMENT '更新人（BaseEntity 自动填充）',
    `update_time` datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_designer_draft_user` (`user_id`, `del_flag`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='桌游设计者草稿表';

-- ------------------------------------------------------------
-- 4. 作品投稿表：设计者提交的游戏文档，审核通过后供上架使用
--    status: PENDING 待审核 / APPROVED 已上架 / REJECTED 已拒绝
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `designer_submission` (
    `id`           bigint       NOT NULL COMMENT '主键（雪花 ID）',
    `user_id`      bigint       NOT NULL COMMENT '投稿设计者 user_id',
    `work_name`    varchar(100) NOT NULL COMMENT '作品名称',
    `game_text`    text         DEFAULT NULL COMMENT '游戏文档文本（YAML）',
    `description`  varchar(1000) DEFAULT NULL COMMENT '作品简介',
    `file_oss_id`  bigint       DEFAULT NULL COMMENT '作品附件 sys_oss.id（pdf/md/doc/docx/txt）',
    `file_name`    varchar(255) DEFAULT NULL COMMENT '作品附件原始文件名',
    `poster_oss_id` bigint      DEFAULT NULL COMMENT '作品海报 sys_oss.id（jpg/png/gif/webp）',
    `poster_name`  varchar(255) DEFAULT NULL COMMENT '作品海报原始文件名',
    `status`       char(10)     NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/APPROVED/REJECTED',
    `review_note`  varchar(500) DEFAULT NULL COMMENT '审核意见',
    `review_by`    bigint       DEFAULT NULL COMMENT '审核人 user_id',
    `review_time`  datetime     DEFAULT NULL COMMENT '审核时间',
    `del_flag`     char(1)      NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 1删除，与全局@TableLogic一致）',
    `create_dept`  bigint       DEFAULT NULL COMMENT '创建部门（BaseEntity 自动填充）',
    `create_by`    bigint       DEFAULT NULL COMMENT '创建人（BaseEntity 自动填充）',
    `create_time`  datetime     DEFAULT NULL COMMENT '创建时间（=投稿时间）',
    `update_by`    bigint       DEFAULT NULL COMMENT '更新人（BaseEntity 自动填充）',
    `update_time`  datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_designer_sub_user` (`user_id`, `del_flag`, `create_time`),
    KEY `idx_designer_sub_status` (`status`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='桌游设计者作品投稿表';

-- ------------------------------------------------------------
-- 5. 审核日志表：身份申请 + 作品投稿的每次审核留痕
--    biz_type: IDENTITY 身份申请 / WORK 作品投稿
--    action:   APPROVE 通过 / REJECT 拒绝
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `designer_audit` (
    `id`          bigint       NOT NULL COMMENT '主键（雪花 ID）',
    `biz_type`    varchar(16)  NOT NULL COMMENT '业务类型：IDENTITY/WORK',
    `biz_id`      bigint       NOT NULL COMMENT '业务记录 id（apply.id 或 submission.id）',
    `target_name` varchar(200) DEFAULT NULL COMMENT '审核对象展示名（昵称或作品名）',
    `user_id`     bigint       DEFAULT NULL COMMENT '申请人/投稿人 user_id',
    `action`      varchar(16)  NOT NULL COMMENT '动作：APPROVE/REJECT',
    `note`        varchar(500) DEFAULT NULL COMMENT '审核意见',
    `review_by`   bigint       DEFAULT NULL COMMENT '审核人 user_id',
    `del_flag`    char(1)      NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 1删除，与全局@TableLogic一致）',
    `create_dept` bigint       DEFAULT NULL COMMENT '创建部门（BaseEntity 自动填充）',
    `create_by`   bigint       DEFAULT NULL COMMENT '创建人（BaseEntity 自动填充）',
    `create_time` datetime     DEFAULT NULL COMMENT '审核时间',
    `update_by`   bigint       DEFAULT NULL COMMENT '更新人（BaseEntity 自动填充）',
    `update_time` datetime     DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_designer_audit_biz` (`biz_type`, `biz_id`),
    KEY `idx_designer_audit_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='桌游设计者审核日志表';

-- ------------------------------------------------------------
-- 增量兼容：已执行过旧版脚本的库，在这里按 information_schema 幂等补列。
-- CREATE TABLE IF NOT EXISTS 不会给已存在的表加列；BaseEntity 会自动读写
-- create_dept / create_by / update_by，缺任意一列都会导致 500（BadSqlGrammar）。
-- ------------------------------------------------------------

-- designer_draft：补 BaseEntity 审计列
SET @sql = (
    SELECT IF(COUNT(*) = 0, 'SELECT 1',
        CONCAT('ALTER TABLE `designer_draft` ADD COLUMN ',
               GROUP_CONCAT(CONCAT('`', c.col, '` ', c.def) SEPARATOR ', ADD COLUMN ')))
    FROM (
        SELECT 'create_dept' AS col, 'bigint DEFAULT NULL COMMENT ''创建部门''' AS def
        UNION ALL SELECT 'create_by',  'bigint DEFAULT NULL COMMENT ''创建人'''
        UNION ALL SELECT 'update_by',  'bigint DEFAULT NULL COMMENT ''更新人'''
    ) c
    WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS ic
        WHERE ic.TABLE_SCHEMA = DATABASE()
          AND ic.TABLE_NAME = 'designer_draft'
          AND ic.COLUMN_NAME = c.col
    )
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- designer_submission：补 BaseEntity 审计列 + 作品附件两列
SET @sql = (
    SELECT IF(COUNT(*) = 0, 'SELECT 1',
        CONCAT('ALTER TABLE `designer_submission` ADD COLUMN ',
               GROUP_CONCAT(CONCAT('`', c.col, '` ', c.def) SEPARATOR ', ADD COLUMN ')))
    FROM (
        SELECT 'create_dept' AS col, 'bigint DEFAULT NULL COMMENT ''创建部门''' AS def
        UNION ALL SELECT 'create_by',   'bigint DEFAULT NULL COMMENT ''创建人'''
        UNION ALL SELECT 'update_by',   'bigint DEFAULT NULL COMMENT ''更新人'''
        UNION ALL SELECT 'file_oss_id',   'bigint DEFAULT NULL COMMENT ''作品附件 sys_oss.id'''
        UNION ALL SELECT 'file_name',     'varchar(255) DEFAULT NULL COMMENT ''作品附件原始文件名'''
        UNION ALL SELECT 'poster_oss_id', 'bigint DEFAULT NULL COMMENT ''作品海报 sys_oss.id'''
        UNION ALL SELECT 'poster_name',   'varchar(255) DEFAULT NULL COMMENT ''作品海报原始文件名'''
    ) c
    WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS ic
        WHERE ic.TABLE_SCHEMA = DATABASE()
          AND ic.TABLE_NAME = 'designer_submission'
          AND ic.COLUMN_NAME = c.col
    )
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- designer_audit：补 BaseEntity 审计列
SET @sql = (
    SELECT IF(COUNT(*) = 0, 'SELECT 1',
        CONCAT('ALTER TABLE `designer_audit` ADD COLUMN ',
               GROUP_CONCAT(CONCAT('`', c.col, '` ', c.def) SEPARATOR ', ADD COLUMN ')))
    FROM (
        SELECT 'create_dept' AS col, 'bigint DEFAULT NULL COMMENT ''创建部门''' AS def
        UNION ALL SELECT 'create_by', 'bigint DEFAULT NULL COMMENT ''创建人'''
        UNION ALL SELECT 'update_by', 'bigint DEFAULT NULL COMMENT ''更新人'''
        UNION ALL SELECT 'update_time', 'datetime DEFAULT NULL COMMENT ''更新时间'''
    ) c
    WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS ic
        WHERE ic.TABLE_SCHEMA = DATABASE()
          AND ic.TABLE_NAME = 'designer_audit'
          AND ic.COLUMN_NAME = c.col
    )
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 自检：
-- SHOW TABLES LIKE 'designer_%';
-- SHOW COLUMNS FROM designer_draft;
-- SHOW COLUMNS FROM designer_submission;
-- SHOW COLUMNS FROM designer_audit;
-- ------------------------------------------------------------

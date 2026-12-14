-- ------------------------------------------------------------
-- DiceGo 用户意见反馈表
--
-- 背景：此前意见只存浏览器 localStorage，管理员与其他设备完全隔离，
-- 导致「用户发送意见管理员看不见」「用户查不到自己发过的意见」。
-- 本脚本把意见落到 boardgame_online 库，管理员查全部、用户查自己的。
--
-- 幂等：可重复执行，CREATE TABLE IF NOT EXISTS。
-- 注意：实体继承 BaseEntity，审计列必须齐全，否则 MyBatis-Plus 自动填充会报
-- Unknown column 'create_dept'（与 designer 表踩过的坑一致）。
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `dicego_feedback` (
    `id`          bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`     bigint       NOT NULL COMMENT '提交人 user_id（后端取登录态）',
    `user_name`   varchar(64)  NOT NULL COMMENT '提交人账号',
    `nick_name`   varchar(64)  DEFAULT NULL COMMENT '提交人昵称',
    `content`     varchar(500) NOT NULL COMMENT '意见内容',
    `status`      char(1)      NOT NULL DEFAULT '0' COMMENT '0 待查看 1 已查看',
    `del_flag`    char(1)      NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 1删除，与全局@TableLogic一致）',
    `create_by`   varchar(64)  DEFAULT NULL COMMENT '创建人',
    `create_dept` bigint       DEFAULT NULL COMMENT '创建部门',
    `update_by`   varchar(64)  DEFAULT NULL COMMENT '更新人',
    `create_time` datetime     DEFAULT NULL COMMENT '提交时间',
    `update_time` datetime     DEFAULT NULL COMMENT '更新时间（=管理员查看时间）',
    PRIMARY KEY (`id`),
    KEY `idx_feedback_user` (`user_id`),
    KEY `idx_feedback_status` (`status`),
    KEY `idx_feedback_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='DiceGo 用户意见反馈';

-- 自检：
-- SHOW COLUMNS FROM dicego_feedback;

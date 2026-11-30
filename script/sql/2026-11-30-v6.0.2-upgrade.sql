-- ============================================================
-- DiceGo v6.0.2 服务器升级脚本（一次性、可重复执行）
-- 日期：2026-11-30
-- 适用库：boardgame_online（已执行过 2026-11-24-v6.0.1-upgrade.sql 的线上库）
-- 全新安装请直接执行 boardgame_online.sql，无需本脚本
-- 用法：mysql -u root -p boardgame_online < 2026-11-30-v6.0.2-upgrade.sql
--
-- v6.0.2 相对 v6.0.1 的数据变更：
--   1. 登记「茂林源记 Root」(id=11) 为可开房对战游戏，zone=strategy，
--      首次写入用 NOW() 让大厅在 14 天窗口内显示 NEW。
--   2. 修正「王权骰铸 Dice Throne」(id=8) 目录项。旧库里该行仍是
--      playable='0' / description='敬请期待' / max_players=2，而大厅会用后端
--      /api/dicego/games 的返回整体覆盖静态目录，导致卡片显示「敬请期待」且无法开房。
--      M5 已把玩法扩展为 2-4 人自由混战，此处一次性对齐最终态。
--      本脚本是最终状态的唯一事实源，可替代 2026-11-30-dice-throne-online.sql /
--      -multiplayer.sql / -directory-fix.sql 三份脚本。
--   3. 清理 sys_message 中重复的版本更新通知（按 message 去重，仅保留最新一条）。
--      VersionNoticeRunner 已改为按 message 列去重，本脚本只清理存量脏数据。
--
-- 说明：本次新增的两款游戏均复用 game_match / game_match_player /
--       game_player_stat 等公共表，无新增表或列；王权骰铸的英雄数值在后端
--       JSON 资源中，不需要入库。
-- 幂等：INSERT ... ON DUPLICATE KEY UPDATE + ROW_NUMBER 去重，可重复执行。
-- ============================================================

SET NAMES utf8mb4;

-- ---------- 0. 防御性补列（v6.0.1 已加过则自动跳过） ----------
-- MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，统一用 information_schema + PREPARE。
SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_definition` ADD COLUMN `zone_code` varchar(32) DEFAULT NULL COMMENT ''大厅分区编码'' AFTER `game_name`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_definition' AND COLUMN_NAME = 'zone_code');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_definition` ADD COLUMN `playable` char(1) NOT NULL DEFAULT ''0'' COMMENT ''是否可玩'' AFTER `zone_code`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_definition' AND COLUMN_NAME = 'playable');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_definition` ADD COLUMN `mechanisms` varchar(255) DEFAULT NULL COMMENT ''机制标签'' AFTER `description`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_definition' AND COLUMN_NAME = 'mechanisms');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_definition` ADD COLUMN `story` varchar(1000) DEFAULT NULL COMMENT ''背景故事'' AFTER `mechanisms`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_definition' AND COLUMN_NAME = 'story');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 1. 茂林源记 Root ----------
INSERT INTO `game_definition`
    (`id`, `game_code`, `game_name`, `min_players`, `max_players`, `rule_version`,
     `icon`, `description`, `zone_code`, `playable`, `mechanisms`, `story`,
     `sort_no`, `status`, `del_flag`, `create_time`)
VALUES (11, 'root', '茂林源记 Root', 2, 4, '1.0',
        '/posters/root.webp', '不对称派系 · 声望竞速 · 2-4 人', 'strategy', '1',
        '不对称派系,长线布局,资源运营,领地控制',
        '猫侯爵筑起工坊，鹰王朝重整飞行秩序，林地联盟在树根下酝酿叛乱，流浪者独行于遗迹之间。四股势力争夺森林的控制权，先积攒够声望者赢得茂林源记。',
        11, '0', '0', NOW())
ON DUPLICATE KEY UPDATE
    `game_name`   = VALUES(`game_name`),
    `min_players` = VALUES(`min_players`),
    `max_players` = VALUES(`max_players`),
    `icon`        = VALUES(`icon`),
    `description` = VALUES(`description`),
    `zone_code`   = VALUES(`zone_code`),
    `playable`    = VALUES(`playable`),
    `mechanisms`  = VALUES(`mechanisms`),
    `story`       = VALUES(`story`),
    `sort_no`     = VALUES(`sort_no`),
    `status`      = '0',
    `del_flag`    = '0',
    `update_time` = NOW();

-- ---------- 2. 王权骰铸 Dice Throne（最终态：2-4 人可玩） ----------
INSERT INTO `game_definition`
    (`id`, `game_code`, `game_name`, `min_players`, `max_players`, `rule_version`,
     `icon`, `description`, `zone_code`, `playable`, `mechanisms`, `story`,
     `sort_no`, `status`, `del_flag`, `create_time`)
VALUES (8, 'dice_throne', '王权骰铸 Dice Throne', 2, 4, '1.0',
        '/posters/diceThrone.webp', '2-4 人英雄混战：骰型发动技能，卡牌改变战局', 'narrative', '1',
        '骰子驱动,角色能力（不对称）,卡牌辅助',
        '英雄各持一枚命运之骰，组合出专属战技。掷出的点数既是武器，也是需要管理人品与风险的赌注。',
        8, '0', '0', '2026-11-01 00:00:00')
ON DUPLICATE KEY UPDATE
    `game_name`   = VALUES(`game_name`),
    `min_players` = VALUES(`min_players`),
    `max_players` = VALUES(`max_players`),
    `icon`        = VALUES(`icon`),
    `description` = VALUES(`description`),
    `zone_code`   = VALUES(`zone_code`),
    `playable`    = VALUES(`playable`),
    `mechanisms`  = VALUES(`mechanisms`),
    `story`       = VALUES(`story`),
    `sort_no`     = VALUES(`sort_no`),
    `status`      = '0',
    `del_flag`    = '0',
    `update_time` = NOW();

-- ---------- 3. 清理重复的版本更新通知 ----------
-- 同一版本标题（message 相同）只保留 message_id 最大的一条。
DELETE FROM `sys_message`
WHERE `message_id` IN (
    SELECT `message_id` FROM (
        SELECT `message_id`,
               ROW_NUMBER() OVER (PARTITION BY `message` ORDER BY `message_id` DESC) AS `rn`
        FROM `sys_message`
        WHERE `source` = 'version'
    ) ranked
    WHERE ranked.`rn` > 1
);

-- ---------- 4. 自检 ----------
-- 期望：root / dice_throne 两行 playable=1、max_players=4；
--       playable_games >= 11；版本通知重复检查返回空结果集。
SELECT `game_code`, `game_name`, `min_players`, `max_players`, `playable`, `zone_code`, `description`
FROM `game_definition`
WHERE `game_code` IN ('root', 'dice_throne');

SELECT COUNT(*) AS `playable_games`
FROM `game_definition`
WHERE `playable` = '1' AND `del_flag` = '0';

SELECT `message`, COUNT(*) AS `cnt`
FROM `sys_message`
WHERE `source` = 'version'
GROUP BY `message`
HAVING `cnt` > 1;

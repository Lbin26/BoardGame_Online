-- ============================================================
-- 增量迁移：登记茂林源记（Root）为可开房对战游戏
-- 日期：2026-11-25
-- 适用：已有 boardgame_online 库（全新安装请执行全量种子脚本）
-- 说明：房间/WS/落库由 dicego-root 模块提供，复用 game_match 等公共表；
--       playable='1' 且 zone_code='strategy'，否则大厅会把前端目录覆盖回不可玩。
-- 使用：mysql -u root -p boardgame_online < 2026-11-25-root-definition.sql
-- ============================================================

SET NAMES utf8mb4;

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
    `del_flag`    = '0';

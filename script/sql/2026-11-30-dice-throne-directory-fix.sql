-- ============================================================
-- 修复：王权骰铸在大厅显示「敬请期待」、无法进入房间层开房
-- 日期：2026-11-30
-- 适用：已有 boardgame_online 库（全新安装由 boardgame_online.sql 种子写入）
-- 根因：game_definition 中 dice_throne 的 playable='0'、description='敬请期待'，
--       大厅 loadGameDefinitions() 会用后端目录覆盖静态目录，卡片因此不可点击。
--       2026-11-30-dice-throne-online.sql / -multiplayer.sql 未执行时即为此状态。
-- 说明：本脚本是最终状态的唯一事实源，可重复执行；
--       M5 已把玩法扩展为 2-4 人自由混战，故 max_players=4。
-- 使用：mysql -u root -p boardgame_online < 2026-11-30-dice-throne-directory-fix.sql
-- ============================================================

SET NAMES utf8mb4;

INSERT INTO `game_definition`
    (`id`, `game_code`, `game_name`, `min_players`, `max_players`, `rule_version`,
     `icon`, `description`, `zone_code`, `playable`, `mechanisms`, `story`,
     `sort_no`, `status`, `del_flag`, `create_time`)
VALUES (8, 'dice_throne', '王权骰铸 Dice Throne', 2, 4, '1.0',
        '/posters/diceThrone.webp', '2-4 人英雄混战：骰型发动技能，卡牌改变战局', 'narrative', '1',
        '骰子驱动,角色能力（不对称）,卡牌辅助',
        '英雄各持一枚命运之骰，组合出专属战技。掷出的点数既是武器，也是需要管理人品与风险的赌注。',
        8, '0', '0', NOW())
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

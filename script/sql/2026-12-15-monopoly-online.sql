-- ------------------------------------------------------------
-- 大富翁 Monopoly：大厅占位 → 可玩上线
--
-- 执行库：boardgame_online
-- 用途：把 2026-12-15-lobby-placeholder-games.sql 里的 monopoly 从占位
--       （playable=0）改为可玩（playable=1），并刷新描述/机制/故事为其正式口径。
--       后端模块 dicego-monopoly、前端 /monopoly/:roomId 已就位；
--       海报 public/posters/monopoly.webp 与 catalog 登记此前已完成。
-- 幂等：按 game_code 更新，可重复执行。
-- ------------------------------------------------------------

SET NAMES utf8mb4;

UPDATE `game_definition`
SET `playable` = '1',
    `description` = '掷骰购地 · 垄断收租 · 2-8 人',
    `mechanisms` = '掷骰驱动,经济管理,谈判议价,拍卖竞价',
    `story` = '两颗骰子决定你的落点：买下地皮、集齐街区、盖房收租，把对手逼到破产。机会与命运卡让每一步都充满变数，最后的地产大亨笑到最后。',
    `min_players` = 2,
    `max_players` = 8,
    `update_time` = NOW()
WHERE `game_code` = 'monopoly' AND `del_flag` = '0';

-- 验收：SELECT game_code, game_name, playable, min_players, max_players
--       FROM game_definition WHERE game_code = 'monopoly';
-- 预期：playable=1, 2-8 人

-- ------------------------------------------------------------
-- 爆炸猫 Exploding Kittens：大厅占位 → 可玩上线
--
-- 执行库：boardgame_online
-- 用途：把 2026-12-15-lobby-placeholder-games.sql 里的 exploding_kittens 从占位
--       （playable=0）改为可玩（playable=1），并刷新描述/机制/故事为其正式口径。
--       后端模块 dicego-explodingkittens、前端 /exploding-kittens/:roomId 已就位；
--       海报 public/posters/explodingKittens.webp 与 catalog 登记此前已完成。
-- 幂等：按 game_code 更新，可重复执行。
-- ------------------------------------------------------------

SET NAMES utf8mb4;

UPDATE `game_definition`
SET `playable` = '1',
    `description` = '摸牌赌命 · 拆弹转嫁 · 2-5 人',
    `mechanisms` = '推运气,手牌管理,风险转嫁',
    `story` = '牌堆里藏着爆炸猫，轮流转到谁都可能引爆。用跳过、预见未来、洗牌化险为夷，赌到最后没炸的人活下来。',
    `min_players` = 2,
    `max_players` = 5,
    `update_time` = NOW()
WHERE `game_code` = 'exploding_kittens' AND `del_flag` = '0';

-- 验收：SELECT game_code, game_name, playable, min_players, max_players
--       FROM game_definition WHERE game_code = 'exploding_kittens';
-- 预期：playable=1, 2-5 人

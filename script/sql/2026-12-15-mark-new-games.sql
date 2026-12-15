-- ------------------------------------------------------------
-- 大富翁 / 爆炸猫：刷新 create_time 以触发大厅 NEW 标
--
-- 执行库：boardgame_online
-- 用途：前端 utils/newGames.ts 用 game_definition.create_time 与当前时间差
--       （≤14 天）判断「NEW」。这两款今天上线，把创建时间刷新到今天，
--       它们就会在各自分区的游戏卡片上显示 NEW 标。
-- 影响范围：仅 monopoly / exploding_kittens 两行，其他字段不动。
-- 幂等：按 game_code 更新，可重复执行；重复执行只会把时间刷到执行当天。
-- ------------------------------------------------------------

SET NAMES utf8mb4;

UPDATE `game_definition`
SET `create_time` = NOW(),
    `update_time` = NOW()
WHERE `game_code` IN ('monopoly', 'exploding_kittens') AND `del_flag` = '0';

-- 验收：SELECT game_code, game_name, create_time
--       FROM game_definition WHERE game_code IN ('monopoly','exploding_kittens');
-- 预期：两行 create_time 为今天，大厅对应卡片显示 NEW。

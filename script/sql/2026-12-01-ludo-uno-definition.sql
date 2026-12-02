-- ------------------------------------------------------------
-- 新增两款在线对战游戏：飞行棋 Ludo、UNO
--
-- 执行库：boardgame_online（与 ry_vue.sql 同库）
-- 幂等：可重复执行；game_code 有唯一键，ON DUPLICATE KEY UPDATE 只刷新定义。
-- 不新建任何游戏专属表：对局数据复用 game_match / game_match_player / game_action_log。
--
-- 前端 key 与 game_code 同名（ludo / uno），无需 KEY_ALIASES 例外。
-- 完工检查：大厅家庭/亲子区出现飞行棋，派对/聚会区出现 UNO，均可建房。
-- ------------------------------------------------------------

SET NAMES utf8mb4;

INSERT INTO `game_definition`
    (`id`, `game_code`, `game_name`, `min_players`, `max_players`, `rule_version`,
     `icon`, `description`, `zone_code`, `playable`, `mechanisms`, `story`,
     `sort_no`, `status`, `del_flag`, `create_time`)
VALUES
    (12, 'ludo', '飞行棋 Ludo', 2, 4, '1.0', NULL,
     '掷骰起飞 · 撞子竞速 · 2-4 人', 'family', '1', '掷骰,竞速,撞子',
     '四色棋子从机场起飞，沿航线奔向终点。掷出六点才能起飞，踩中对手就把它送回机场，最先让四枚棋子全部抵达的人称霸棋盘。',
     12, '0', '0', NOW()),
    (13, 'uno', 'UNO', 2, 6, '1.0', NULL,
     '颜色数字 · 功能牌 · 2-6 人', 'party', '1', '颜色匹配,手牌管理,反应',
     '按颜色或数字跟牌，跳过、反转、抽二打乱节奏。出完手牌前别忘了喊一声 UNO——否则被抓到就要罚抽两张。',
     13, '0', '0', NOW())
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

-- 自检：应各返回一行且 playable = 1
-- SELECT game_code, game_name, zone_code, playable FROM game_definition WHERE game_code IN ('ludo','uno');

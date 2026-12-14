-- ------------------------------------------------------------
-- DiceGo v6.0.3 数据库增量升级（幂等，可重复执行）
--
-- 目标库：boardgame_online
-- 来源：合并 2026-12-01 三份零散迁移
--   1) 2026-12-01-admin-permission-grant.sql  超管角色补齐菜单权限
--   2) 2026-12-01-root-under-construction.sql 茂林源记标记施工中
--   3) 2026-12-01-ludo-uno-definition.sql     新增飞行棋 / UNO
--
-- 上线内容：管理员后台、飞行棋 Ludo、UNO、root 施工中下线
-- 注意：v6.0.2 的升级脚本会把 root 设为 playable=1，本脚本在其后执行
--       把它改回 0；root 已于 2026-12-06 解锁，无需再执行本段，恢复脚本见 2026-12-06-root-unlock.sql。
-- ------------------------------------------------------------

SET NAMES utf8mb4;

-- ============================================================
-- 1. 为 superadmin 角色补齐全部在用菜单与按钮权限
--    业务超管不走框架内置 admin 的 *:*:* 硬编码，需显式授权，
--    否则 /system/user/list、system:user:edit/remove 会 403。
-- ============================================================
SET @super_role_id = (
    SELECT role_id FROM sys_role
     WHERE role_key = 'superadmin' AND del_flag = '0'
     LIMIT 1
);

--    注意：sys_menu 没有 del_flag 列，用 status='0' 过滤停用菜单。
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT @super_role_id, m.menu_id
  FROM sys_menu m
 WHERE m.status = '0'
   AND @super_role_id IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys_role_menu rm
        WHERE rm.role_id = @super_role_id
          AND rm.menu_id = m.menu_id
   );

-- ============================================================
-- 2. 茂林源记（root）标记施工中并下线入口
--    前端 catalog.ts 的 UNDER_CONSTRUCTION_KEYS 也会强制覆盖。
-- ============================================================
UPDATE `game_definition`
   SET `playable`    = '0',
       `description` = '施工中 · 暂未开放',
       `update_time` = NOW()
 WHERE `game_code` = 'root'
   AND `del_flag`  = '0';

-- ============================================================
-- 3. 新增飞行棋 Ludo(id=12) 与 UNO(id=13)
--    不建游戏专属表，对局数据复用 game_match / game_match_player /
--    game_action_log；game_code 有唯一键，重复执行只刷新定义。
-- ============================================================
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

-- ============================================================
-- 自检输出
-- ============================================================
SELECT '=== 1. superadmin 授权数（应 > 0）===' AS check_item;
SELECT COUNT(*) AS granted_menus
  FROM sys_role_menu rm
  JOIN sys_role r ON r.role_id = rm.role_id
 WHERE r.role_key = 'superadmin' AND r.del_flag = '0';

SELECT '=== 2. 关键游戏状态 ===' AS check_item;
SELECT game_code, game_name, playable, max_players, zone_code
  FROM game_definition
 WHERE game_code IN ('root', 'ludo', 'uno')
 ORDER BY id;

SELECT '=== 3. 可玩游戏总数（应为 8：原 7 款中 root 下线 + ludo/uno 上线）===' AS check_item;
SELECT COUNT(*) AS playable_games FROM game_definition WHERE playable = '1' AND del_flag = '0';

-- ------------------------------------------------------------
-- 茂林源记（root）标记为施工中并下线入口
--
-- 执行库：boardgame_online（与 ry_vue.sql 同库）
-- 幂等：可重复执行。仅改游戏定义状态，不删除任何数据。
--
-- 前端 catalog.ts 另有 UNDER_CONSTRUCTION_KEYS 强制覆盖，
-- 即使本脚本未执行，大厅也不会显示 root 为可玩。
-- 已于 2026-12-06 解锁：不要再执行本脚本；恢复上线请执行 2026-12-06-root-unlock.sql。
-- ------------------------------------------------------------

UPDATE `game_definition`
   SET `playable`    = '0',
       `description` = '施工中 · 暂未开放',
       `update_time` = NOW()
 WHERE `game_code` = 'root'
   AND `del_flag` = '0';

-- 自检：应为 playable = 0
-- SELECT game_code, game_name, playable, description FROM game_definition WHERE game_code = 'root';

-- ------------------------------------------------------------
-- 茂林源记（root）解锁：恢复为可开房对战游戏
--
-- 执行库：boardgame_online（与 ry_vue.sql 同库）
-- 背景：2026-12-01 / 12-02 的升级脚本把 root 置为 playable='0'（施工中），
--       现 Root 模块已完工，本脚本将其恢复上线。
-- 幂等：可重复执行。仅改游戏定义状态，不删除任何数据。
-- 使用：mysql -u root -p boardgame_online < 2026-12-06-root-unlock.sql
--
-- 配套（已在代码中完成，无需在本脚本处理）：
--   1) RootController.UNDER_CONSTRUCTION = false
--   2) 前端 catalog.ts：root 从 UNDER_CONSTRUCTION_KEYS 移除、playable=true
--   3) 前端 router/index.ts：两条 root 路由移除 underConstruction meta
-- ------------------------------------------------------------

SET NAMES utf8mb4;

UPDATE `game_definition`
   SET `playable`    = '1',
       `description` = '森林夺权 · 不对称派系 · 2-4 人',
       `zone_code`   = 'strategy',
       `update_time` = NOW()
 WHERE `game_code` = 'root'
   AND `del_flag`  = '0';

-- 自检：应为 playable = 1
SELECT game_code, game_name, playable, description
  FROM game_definition
 WHERE game_code = 'root' AND del_flag = '0';

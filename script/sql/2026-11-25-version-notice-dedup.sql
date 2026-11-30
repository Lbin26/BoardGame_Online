-- ============================================================
-- 数据修复：清理 sys_message 中重复的版本更新通知
-- 日期：2026-11-25
-- 背景：VersionNoticeRunner 早期按 sys_message.title 去重，而 RuoYi 落库时
--       title 被硬编码为「通知公告消息」，去重失效，每次应用启动都会
--       广播一条版本通知，导致消息中心出现多条重复的版本更新。
--       代码已改为按 message（版本标题）去重，本脚本用于清理存量重复数据。
-- 策略：同一版本标题（message 相同）只保留 message_id 最大的一条，其余删除。
-- 幂等：可重复执行；每版本仅一条时不会影响任何行。
-- 用法：mysql -u root -p boardgame_online < 2026-11-25-version-notice-dedup.sql
-- ============================================================

SET NAMES utf8mb4;

DELETE FROM sys_message
WHERE message_id IN (
    SELECT message_id FROM (
        SELECT message_id,
               ROW_NUMBER() OVER (PARTITION BY message ORDER BY message_id DESC) AS rn
        FROM sys_message
        WHERE source = 'version'
    ) ranked
    WHERE ranked.rn > 1
);

-- 自检：每个版本标题应只剩一条
-- SELECT message, COUNT(*) AS cnt FROM sys_message
--  WHERE source = 'version' GROUP BY message HAVING cnt > 1;

-- 王权骰铸 M5：从固定 2 人扩展为 2-4 人自由混战。
-- 已有数据库执行本脚本即可；全新库已由种子文件直接写入 max_players = 4。
UPDATE `game_definition`
SET `max_players` = 4,
    `description` = '2-4 人英雄混战：骰型发动技能，卡牌改变战局',
    `update_time` = NOW()
WHERE `game_code` = 'dice_throne'
  AND `del_flag` = '0';

-- 王权骰铸 M2：把目录项从「敬请期待」切到在线可玩（固定 2 人）
UPDATE `game_definition`
SET `playable` = '1',
    `min_players` = 2,
    `max_players` = 2,
    `description` = '2 人异步英雄对战：骰型发动技能，卡牌改变战局',
    `update_time` = NOW()
WHERE `game_code` = 'dice_throne'
  AND `del_flag` = '0';

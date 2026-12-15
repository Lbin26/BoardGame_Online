-- ------------------------------------------------------------
-- 大厅分区占位游戏：12 款国内普及 / 有公认中文译名的桌游
--
-- 执行库：boardgame_online
-- 用途：仅占位展示（playable=0，卡片显示「敬请期待」，不可建房）。
--       海报由用户后续提供，放到 boardgame-ui/public/posters/{前端key}.webp
--       并在 src/constants/catalog.ts 的 POSTER_GAME_KEYS 登记后才显示海报；
--       未登记前卡片用分区色块兜底，不会出现裂图。
--
-- 分区补齐：family/card 原各 1 款 → 各 4 款；六区最终 5/4/4/4/4/4。
-- 幂等：game_code 有唯一键，ON DUPLICATE KEY UPDATE 只刷新定义，可重复执行。
-- create_time 用旧日期，避免 12 张占位卡同时打 NEW 标。
--
-- 前端 key（海报文件名）由 game_code 去下划线转驼峰得到，见每行注释。
-- ------------------------------------------------------------

SET NAMES utf8mb4;

INSERT INTO `game_definition`
    (`id`, `game_code`, `game_name`, `min_players`, `max_players`, `rule_version`,
     `icon`, `description`, `zone_code`, `playable`, `mechanisms`, `story`,
     `sort_no`, `status`, `del_flag`, `create_time`)
VALUES
    -- 卡牌构筑 card（前端 key: sanguosha）
    (14, 'sanguosha', '三国杀', 2, 10, '1.0', NULL,
     '身份博弈 · 手牌响应 · 2-10 人', 'card', '0', '隐藏身份,手牌管理,角色能力',
     '主忠反内同坐一桌，杀、闪、桃在指尖流转。出牌即表态，藏身份、识敌我，直到最后一方站到最后。',
     14, '0', '0', '2026-01-01 00:00:00'),
    -- 卡牌构筑 card（前端 key: loveLetter）
    (15, 'love_letter', '情书 Love Letter', 2, 4, '1.0', NULL,
     '手牌取舍 · 猜身份推理 · 2-4 人', 'card', '0', '手牌管理,猜身份,逻辑推理',
     '每人手中只有两张牌，打出一张、留下悬念。用有限的线索猜出公爵小姐的守护者是谁，推理最准的人赢得芳心。',
     15, '0', '0', '2026-01-01 00:00:00'),
    -- 卡牌构筑 card（前端 key: hanabi）
    (16, 'hanabi', '花火 Hanabi', 2, 5, '1.0', NULL,
     '合作 · 有限信息推理 · 2-5 人', 'card', '0', '合作,手牌推理,有限信息',
     '你能看见所有人的手牌，唯独看不见自己的。用一次次提示帮同伴理清花色与顺序，在烟火熄灭前完成整套礼花。',
     16, '0', '0', '2026-01-01 00:00:00'),

    -- 家庭/亲子 family（前端 key: monopoly）
    (17, 'monopoly', '大富翁 Monopoly', 2, 6, '1.0', NULL,
     '掷骰购地 · 收租经营 · 2-6 人', 'family', '0', '掷骰,地产经营,交易',
     '掷骰绕行棋盘，买地、盖房、收租，把对手逼到破产。运气与算计交织，看谁最终成为地产大亨。',
     17, '0', '0', '2026-01-01 00:00:00'),
    -- 家庭/亲子 family（前端 key: ticketToRide）
    (18, 'ticket_to_ride', '车票之旅 Ticket to Ride', 2, 5, '1.0', NULL,
     '路线规划 · 成套车厢 · 2-5 人', 'family', '0', '路线构建,成套收集,目标计分',
     '手握目的地车票，抽车厢、抢线路，在地图上一条条连起自己的铁路。谁的连接更远、更准，谁就赢得这趟旅程。',
     18, '0', '0', '2026-01-01 00:00:00'),
    -- 家庭/亲子 family（前端 key: catan）
    (19, 'catan', '卡坦岛 Catan', 3, 4, '1.0', NULL,
     '资源生产 · 交易建造 · 3-4 人', 'family', '0', '资源管理,交易,建造',
     '在六边形荒岛上抢地盘、产资源、修路建城。和对手交换稀缺物资，用最巧的布局先把定居点铺满全岛。',
     19, '0', '0', '2026-01-01 00:00:00'),

    -- 叙事/身份 narrative（前端 key: werewolf）
    (20, 'werewolf', '狼人杀 Werewolf', 6, 12, '1.0', NULL,
     '隐藏身份 · 发言推理 · 6-12 人', 'narrative', '0', '隐藏身份,投票,逻辑推理',
     '月黑风高，狼人在暗处猎杀，村民在白天辩论放逐。每一句发言都可能是谎言，活到最后的阵营才算胜利。',
     20, '0', '0', '2026-01-01 00:00:00'),
    -- 叙事/身份 narrative（前端 key: dixit）
    (21, 'dixit', '只言片语 Dixit', 3, 6, '1.0', NULL,
     '图片联想 · 猜词投票 · 3-6 人', 'narrative', '0', '图片联想,投票,猜图',
     '挑一张奇幻卡牌，只说一个词或一句话。别人从一堆画里找出你的那张——说得太露骨会被猜中，太隐晦又无人问津。',
     21, '0', '0', '2026-01-01 00:00:00'),

    -- 策略/重策 strategy（前端 key: carcassonne）
    (22, 'carcassonne', '卡卡颂 Carcassonne', 2, 5, '1.0', NULL,
     '板块拼接 · 领地计分 · 2-5 人', 'strategy', '0', '板块拼接,领地控制,计分',
     '一块块拼出城堡、道路与修道院，把随从放在恰好的位置。版图在手中生长，最先占稳地盘的人赢得卡卡颂。',
     22, '0', '0', '2026-01-01 00:00:00'),
    -- 策略/重策 strategy（前端 key: citadels）
    (23, 'citadels', '富饶之城 Citadels', 2, 8, '1.0', NULL,
     '暗选角色 · 区域建造 · 2-8 人', 'strategy', '0', '暗选角色,区域建造,手牌管理',
     '每轮暗中挑选角色，刺客、盗贼、建筑师各怀心思。招揽追随者、盖起城区，率先建成八座建筑者统治全城。',
     23, '0', '0', '2026-01-01 00:00:00'),

    -- 派对/聚会 party（前端 key: explodingKittens）
    (24, 'exploding_kittens', '爆炸猫 Exploding Kittens', 2, 5, '1.0', NULL,
     '摸牌赌命 · 拆弹转嫁 · 2-5 人', 'party', '0', '推运气,手牌管理,风险转嫁',
     '牌堆里藏着爆炸猫，轮流转到谁都可能引爆。用跳过、查看、洗牌化险为夷，赌到最后没炸的人活下来。',
     24, '0', '0', '2026-01-01 00:00:00'),
    -- 抽象/双人 abstract（前端 key: connectFour）
    (25, 'connect_four', '四子棋 Connect Four', 2, 2, '1.0', NULL,
     '连线成四 · 完全信息 · 2 人', 'abstract', '0', '完全信息,连线,纯逻辑',
     '把棋子从上方投进格子，横竖斜先连成四子者胜。规则简单到一句话，变化却藏满整盘陷阱。',
     25, '0', '0', '2026-01-01 00:00:00')
ON DUPLICATE KEY UPDATE
    `game_name`   = VALUES(`game_name`),
    `min_players` = VALUES(`min_players`),
    `max_players` = VALUES(`max_players`),
    `description` = VALUES(`description`),
    `zone_code`   = VALUES(`zone_code`),
    `playable`    = VALUES(`playable`),
    `mechanisms`  = VALUES(`mechanisms`),
    `story`       = VALUES(`story`),
    `sort_no`     = VALUES(`sort_no`),
    `status`      = '0',
    `del_flag`    = '0',
    `update_time` = NOW();

-- 完工检查：应返回 12 行，全部 playable = 0
-- SELECT game_code, game_name, zone_code, playable FROM game_definition
-- WHERE game_code IN ('sanguosha','love_letter','hanabi','monopoly','ticket_to_ride','catan',
--   'werewolf','dixit','carcassonne','citadels','exploding_kittens','connect_four')
-- ORDER BY sort_no;

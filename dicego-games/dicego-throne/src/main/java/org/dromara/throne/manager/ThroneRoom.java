package org.dromara.throne.manager;

import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.config.ThroneConstants;
import org.dromara.throne.domain.AutoAction;
import org.dromara.throne.domain.CardInstance;
import org.dromara.throne.domain.DiceRollState;
import org.dromara.throne.domain.GameLogEntry;
import org.dromara.throne.domain.GameState;
import org.dromara.throne.domain.HeroDefinition;
import org.dromara.throne.domain.PlayerPublicState;
import org.dromara.throne.domain.PlayerView;
import org.dromara.throne.domain.SkillDefinition;
import org.dromara.throne.domain.SkillOptions;
import org.dromara.throne.domain.SkillPreview;
import org.dromara.throne.domain.ThronePlayer;
import org.dromara.throne.engine.CardManager;
import org.dromara.throne.engine.CardUseResult;
import org.dromara.throne.engine.DefenseResult;
import org.dromara.throne.engine.DiceEngine;
import org.dromara.throne.engine.PatternMatch;
import org.dromara.throne.engine.SkillResolution;
import org.dromara.throne.engine.SkillResult;
import org.dromara.throne.engine.SkillResolver;
import org.dromara.throne.engine.TurnManager;
import org.dromara.throne.enums.LogType;
import org.dromara.throne.enums.TokenType;
import org.dromara.throne.enums.TurnPhase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * 王权投铸对局聚合根（M1 纯规则内核）。
 * 不含 socket / 登录 / 持久化；M2 再接 AbstractGameWebSocketHandler 与 LoginHelper。
 *
 * 相对源项目的修正：
 *  - pendingAttack 死路径删除，防御统一由技能结算自动完成；
 *  - UPKEEP 在每位玩家回合开始时真正执行，INCOME 首回合跳过按注释落地；
 *  - 虚弱减半只在 SkillResolver / CardManager 各做一次，房间层不再重复；
 *  - 公共状态不含手牌内容，私有视图单独下发。
 */
public class ThroneRoom {
    /** 2-4 人自由混战；胜负为「最后一名存活者」。 */
    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;

    private final String id;
    private final Random random;
    private final DiceEngine diceEngine;
    private final SkillResolver skillResolver;
    private final CardManager cardManager;
    private final Map<String, ThronePlayer> players = new LinkedHashMap<>();
    private final Map<String, String> heroSelections = new LinkedHashMap<>();
    private final List<String> turnOrder = new ArrayList<>();
    private final TurnManager turnManager = new TurnManager();
    private final List<GameLogEntry> log = new ArrayList<>();

    private int currentTurnIndex;
    private DiceRollState diceRoll;
    private boolean firstTurn = true;
    private boolean started;
    /** 允许并列：同归于尽时所有出局者并列获胜。空列表表示对局未结束。 */
    private List<String> winnerIds = List.of();
    /** 当前行动者的绝对截止时间；由适配层按在线/AFK 状态缩短，规则内核本身不读连接。 */
    private long actionDeadlineAt = Long.MAX_VALUE;

    public ThroneRoom(String id) {
        this(id, new Random());
    }

    public ThroneRoom(String id, Random random) {
        this.id = id;
        this.random = random;
        this.diceEngine = new DiceEngine(random);
        this.skillResolver = new SkillResolver(random, diceEngine);
        this.cardManager = new CardManager();
    }

    public String id() {
        return id;
    }

    public boolean isStarted() {
        return started;
    }

    public TurnPhase phase() {
        return winnerIds.isEmpty() ? turnManager.current() : TurnPhase.GAME_OVER;
    }

    /** 兼容单胜者消费方；真正的主模型是 winnerIds。 */
    public String winnerId() {
        return winnerIds.isEmpty() ? null : winnerIds.get(0);
    }

    public List<String> winnerIds() {
        return winnerIds;
    }

    public ThronePlayer currentPlayer() {
        if (turnOrder.isEmpty()) {
            return null;
        }
        return players.get(turnOrder.get(currentTurnIndex));
    }

    public ThronePlayer player(String playerId) {
        return players.get(playerId);
    }

    public ThronePlayer addPlayer(String playerId, String name) {
        if (started) {
            throw new IllegalStateException("对局已开始，不能加入玩家");
        }
        if (players.size() >= MAX_PLAYERS) {
            throw new IllegalStateException("房间已满");
        }
        ThronePlayer player = new ThronePlayer(playerId, name, random);
        players.put(playerId, player);
        return player;
    }

    public void selectHero(String playerId, String heroId) {
        if (!players.containsKey(playerId) || HeroRegistry.get(heroId) == null) {
            throw new IllegalArgumentException("玩家或英雄不存在");
        }
        heroSelections.put(playerId, heroId);
    }

    public boolean allPlayersReady() {
        return players.size() >= MIN_PLAYERS && heroSelections.keySet().containsAll(players.keySet());
    }

    /** 初始化英雄、牌库、先手与首个回合的 UPKEEP。 */
    public void startGame() {
        if (started || !allPlayersReady()) {
            throw new IllegalStateException("玩家未全部选择英雄");
        }
        started = true;
        turnOrder.clear();
        turnOrder.addAll(players.keySet());
        Collections.shuffle(turnOrder, random);
        currentTurnIndex = 0;
        firstTurn = true;
        winnerIds = List.of();
        diceRoll = null;

        for (Map.Entry<String, String> entry : heroSelections.entrySet()) {
            ThronePlayer player = players.get(entry.getKey());
            HeroDefinition hero = HeroRegistry.get(entry.getValue());
            player.setHero(hero.id(), hero.maxHp());
            player.initDeck(cardManager.createDeck(hero), random);
        }

        turnManager.reset();
        addLog("system", "", "对局开始，先手: " + currentPlayer().name(), LogType.SYSTEM);
        resolveUpkeep(currentPlayer());
        resetDeadline(System.currentTimeMillis());
    }

    /** 推进阶段；一回合走完时切到下一位玩家并执行其 UPKEEP。 */
    public PhaseChange advancePhase() {
        if (!started || turnManager.isGameOver()) {
            return new PhaseChange(phase(), false, currentPlayer() == null ? null : currentPlayer().id());
        }

        var next = turnManager.advance();
        diceRoll = null;
        if (next.isEmpty()) {
            ThronePlayer previous = currentPlayer();
            if (previous != null) {
                previous.clearTurnTracking();
                previous.removeToken(TokenType.WEAKNESS, previous.getTokenStacks(TokenType.WEAKNESS));
                previous.removeToken(TokenType.TAUNT, previous.getTokenStacks(TokenType.TAUNT));
                previous.setTauntSourceId(null);
            }
            currentTurnIndex = nextAliveIndex(currentTurnIndex);
            turnManager.reset();
            firstTurn = false;
            ThronePlayer nextPlayer = currentPlayer();
            addLog("system", "", "轮到 " + nextPlayer.name(), LogType.SYSTEM);
            resolveUpkeep(nextPlayer);
            resetDeadline(System.currentTimeMillis());
            return new PhaseChange(null, true, nextPlayer.id());
        }

        TurnPhase newPhase = next.get();
        if (newPhase == TurnPhase.INCOME) {
            ThronePlayer active = currentPlayer();
            if (firstTurn) {
                addLog(active.id(), active.name(), "首回合跳过收入阶段", LogType.SYSTEM);
            } else {
                active.gainCP(1);
                active.drawCard();
                addLog(active.id(), active.name(), "收入阶段: 抽1张牌，获得1点CP", LogType.SYSTEM);
            }
        }
        resetDeadline(System.currentTimeMillis());
        return new PhaseChange(newPhase, false, currentPlayer().id());
    }

    /** 首次投掷 keptFlags 传 null；重投时列表长度必须与当前骰子数一致。 */
    public DiceRollState rollDice(String playerId, List<Boolean> keptFlags) {
        requireActiveTurn(playerId);
        ThronePlayer player = players.get(playerId);
        HeroDefinition hero = HeroRegistry.get(player.heroId());

        List<Integer> values;
        List<Boolean> kept;
        int rerollsLeft;
        if (diceRoll == null) {
            values = diceEngine.roll(ThroneConstants.DICE_COUNT);
            kept = Collections.nCopies(ThroneConstants.DICE_COUNT, false);
            rerollsLeft = ThroneConstants.MAX_REROLLS;
        } else {
            if (keptFlags == null || keptFlags.size() != diceRoll.values().size()) {
                throw new IllegalArgumentException("重投必须提供与骰子数一致的保留标记");
            }
            if (diceRoll.rerollsLeft() <= 0) {
                throw new IllegalStateException("没有剩余重投次数");
            }
            values = new ArrayList<>(diceRoll.values());
            kept = List.copyOf(keptFlags);
            for (int i = 0; i < values.size(); i++) {
                if (!kept.get(i)) {
                    values.set(i, random.nextInt(6) + 1);
                }
            }
            rerollsLeft = diceRoll.rerollsLeft() - 1;
        }

        List<String> faces = diceEngine.translateFaces(values, hero);
        diceRoll = new DiceRollState(values, faces, kept, rerollsLeft, ThroneConstants.MAX_REROLLS);
        addLog(playerId, player.name(), "投掷骰子: [" + String.join(", ", faces) + "] (剩余重投: " + rerollsLeft + ")",
            LogType.ACTION);
        resetDeadline(System.currentTimeMillis());
        return diceRoll;
    }

    /** 技能结算：默认启用全部可选指示物效果。 */
    public SkillResolution resolveSkill(String playerId, String skillId, String targetId) {
        return resolveSkill(playerId, skillId, targetId, SkillOptions.ALL);
    }

    /** 释放前预估：校验与结算共用同一套骰型/指示物判断，但不修改任何状态。 */
    public SkillPreview previewSkill(String playerId, String skillId, String targetId, SkillOptions options) {
        ThronePlayer source = players.get(playerId);
        ThronePlayer target = players.get(targetId);
        if (source == null || target == null || target.id().equals(source.id()) || diceRoll == null) {
            return null;
        }
        HeroDefinition hero = HeroRegistry.get(source.heroId());
        SkillDefinition skill = hero == null ? null : hero.skill(skillId);
        if (skill == null) {
            return null;
        }
        PatternMatch match = diceEngine.matchPattern(diceRoll.faces(), skill.requiredPattern());
        if (!match.matched()) {
            return null;
        }
        return skillResolver.preview(skill, source, target, hero, match,
            source.hasUpgrade(skillId), options);
    }

    /** 技能结算：校验骰型 → 倒地处理 → 结算 → 自动防御 → 落阶段。 */
    public SkillResolution resolveSkill(String playerId, String skillId, String targetId, SkillOptions options) {
        requireActiveTurn(playerId);
        ThronePlayer source = players.get(playerId);
        ThronePlayer target = players.get(targetId);
        if (target == null || target.id().equals(source.id())) {
            return SkillResolution.fail("目标玩家无效");
        }
        if (source.hasToken(TokenType.TAUNT) && source.tauntSourceId() != null
            && !source.tauntSourceId().equals(target.id())) {
            ThronePlayer taunter = players.get(source.tauntSourceId());
            return SkillResolution.fail("受嘲讽影响，本回合只能攻击 " + (taunter == null ? "施加者" : taunter.name()));
        }
        if (diceRoll == null) {
            return SkillResolution.fail("请先投掷骰子");
        }

        HeroDefinition hero = HeroRegistry.get(source.heroId());
        SkillDefinition skill = hero.skill(skillId);
        if (skill == null) {
            return SkillResolution.fail("技能不存在");
        }

        PatternMatch match = diceEngine.matchPattern(diceRoll.faces(), skill.requiredPattern());
        if (!match.matched()) {
            return SkillResolution.fail("骰面不满足技能条件");
        }

        if (source.hasToken(TokenType.KNOCKDOWN)) {
            if (source.spendCP(2)) {
                source.removeToken(TokenType.KNOCKDOWN, 1);
                addLog(playerId, source.name(), "花费2CP移除倒地", LogType.ACTION);
            } else {
                source.removeToken(TokenType.KNOCKDOWN, 1);
                diceRoll = null;
                turnManager.goTo(TurnPhase.MAIN_2);
                addLog(playerId, source.name(), "倒地效果: 跳过进攻投掷阶段", LogType.SYSTEM);
                resetDeadline(System.currentTimeMillis());
                return SkillResolution.skip();
            }
        }

        SkillResult result = skillResolver.resolve(skill, source, target, hero, match,
            source.hasUpgrade(skillId), options);
        List<String> allEffects = new ArrayList<>(result.effects());
        addLog(playerId, source.name(), "发动【" + result.skillName() + "】→ " + target.name(), LogType.SKILL);
        if (result.damage() > 0) {
            addLog(playerId, source.name(), "造成" + result.damage() + "点伤害", LogType.DAMAGE);
        }
        for (String effect : result.effects()) {
            addLog("system", "", effect, LogType.SYSTEM);
        }

        int baseEffectCount = result.effects().size();
        int finalDamage = result.damage();
        if (result.attack() && finalDamage > 0) {
            List<ThronePlayer> victims = new ArrayList<>();
            victims.add(target);
            // 群体技能对除自己外的所有存活对手生效，各自独立投防御骰。
            if (SkillResolver.isAreaAttack(skill)) {
                for (ThronePlayer other : players.values()) {
                    if (isAlive(other) && !other.id().equals(source.id()) && !other.id().equals(target.id())) {
                        victims.add(other);
                    }
                }
                if (victims.size() > 1) {
                    allEffects.add("群体技能: 同时命中 " + victims.size() + " 名对手");
                }
            }
            int areaBase = result.baseDamage();
            boolean primary = true;
            for (ThronePlayer victim : victims) {
                int incoming = primary ? finalDamage : areaBase;
                if (!primary && victim.hasToken(TokenType.WEAKNESS)) {
                    incoming = (int) Math.floor(incoming / 2.0);
                    allEffects.add(victim.name() + " 处于虚弱，伤害减半为" + incoming);
                }
                int dealt = applyAttackToVictim(source, victim, incoming,
                    result.unblockable(), allEffects, primary);
                victim.markAttackedBy(source.id());
                if (primary) {
                    finalDamage = dealt;
                    primary = false;
                }
            }
            result = new SkillResult(result.skillId(), result.skillName(), result.sourceId(), result.targetId(),
                finalDamage, areaBase, result.healing(), result.attack(), result.unblockable(), allEffects,
                result.tokenChanges(), result.extraRoll());
        }
        for (int i = baseEffectCount; i < allEffects.size(); i++) {
            addLog("system", "", allEffects.get(i), LogType.SYSTEM);
        }

        if (result.healing() > 0) {
            addLog(playerId, source.name(), "回复" + result.healing() + "点HP", LogType.SYSTEM);
        }
        diceRoll = null;
        turnManager.goTo(TurnPhase.MAIN_2);
        checkGameOver();
        resetDeadline(System.currentTimeMillis());
        return SkillResolution.ok(result);
    }

    public CardUseResult playCard(String playerId, String cardId, String targetId) {
        ThronePlayer player = players.get(playerId);
        if (player == null || player.hand().stream().noneMatch(c -> c.id().equals(cardId))) {
            return CardUseResult.fail("玩家或卡牌不存在");
        }
        CardInstance card = player.hand().stream().filter(c -> c.id().equals(cardId)).findFirst().orElseThrow();
        ThronePlayer target = targetId == null ? firstOpponent(playerId) : players.get(targetId);
        CardUseResult result = cardManager.use(card, player, target, HeroRegistry.get(player.heroId()));
        if (result.success()) {
            addLog(playerId, player.name(), result.message(), LogType.ACTION);
            checkGameOver();
            resetDeadline(System.currentTimeMillis());
        }
        return result;
    }

    public CardUseResult discardCard(String playerId, String cardId) {
        ThronePlayer player = players.get(playerId);
        if (player == null) {
            return CardUseResult.fail("玩家不存在");
        }
        CardInstance card = player.discardCard(cardId);
        if (card == null) {
            return CardUseResult.fail("卡牌不存在");
        }
        String message = "弃掉【" + card.name() + "】，获得1点CP";
        addLog(playerId, player.name(), message, LogType.ACTION);
        resetDeadline(System.currentTimeMillis());
        return new CardUseResult(true, message, List.of());
    }

    /** 弃牌阶段：手牌超过上限时从末尾弃到上限，每张换 1 CP。 */
    public List<CardInstance> resolveDiscardPhase(String playerId) {
        ThronePlayer player = players.get(playerId);
        if (player == null) {
            return List.of();
        }
        List<CardInstance> discarded = new ArrayList<>();
        while (player.hand().size() > ThroneConstants.MAX_HAND_SIZE) {
            CardInstance card = player.hand().remove(player.hand().size() - 1);
            player.discardPile().add(card);
            player.gainCP(ThroneConstants.CP_PER_DISCARD);
            discarded.add(card);
            addLog(playerId, player.name(), "手牌超限弃牌: 【" + card.name() + "】", LogType.SYSTEM);
        }
        return discarded;
    }

    /**
     * 最后一名存活者获胜；同归于尽时所有玩家并列。
     * 2 人局行为与旧版一致，3-4 人局不再「死 1 人就提前结束」。
     */
    public Winner checkGameOver() {
        if (!winnerIds.isEmpty()) {
            return winner();
        }
        List<ThronePlayer> alive = players.values().stream().filter(this::isAlive).toList();
        if (alive.size() > 1) {
            return null;
        }
        List<ThronePlayer> winners = alive.isEmpty() ? List.copyOf(players.values()) : alive;
        winnerIds = winners.stream().map(ThronePlayer::id).toList();
        List<String> names = winners.stream().map(ThronePlayer::name).toList();
        turnManager.finish();
        addLog("system", "", String.join("、", names) + " 获胜", LogType.SYSTEM);
        return new Winner(winnerIds, names);
    }

    /** 已结束的对局取当前胜者；未结束返回 null。 */
    public Winner winner() {
        if (winnerIds.isEmpty()) {
            return null;
        }
        return new Winner(winnerIds, winnerIds.stream().map(id -> players.get(id).name()).toList());
    }

    // ---- 超时托管 ----

    /** 真实操作后重置倒计时；now 由调用方给出，便于单测注入时间。 */
    public void resetDeadline(long now) {
        actionDeadlineAt = now + ThroneConstants.ACTION_TIMEOUT_MS;
    }

    /** 断线/AFK 时把当前行动者的倒计时提前，但不会把它推后。 */
    public void expediteDeadline(long now, long graceMs) {
        actionDeadlineAt = Math.min(actionDeadlineAt, now + Math.max(0, graceMs));
    }

    public long actionDeadlineAt() {
        return actionDeadlineAt;
    }

    /**
     * 到期代为执行一步：进攻投掷阶段先投骰、下一拍结算首个匹配技能（无匹配则推进），
     * 其余阶段直接推进。每次动作后重置倒计时，由超时任务下一拍继续驱动。
     */
    public Optional<AutoAction> autoAction(long now) {
        if (!started || !winnerIds.isEmpty() || now < actionDeadlineAt) {
            return Optional.empty();
        }
        ThronePlayer active = currentPlayer();
        if (active == null) {
            return Optional.empty();
        }

        AutoAction outcome;
        if (phase() == TurnPhase.ATTACK_ROLL) {
            if (diceRoll == null) {
                DiceRollState roll = rollDice(active.id(), null);
                outcome = new AutoAction(active.id(), "ROLL", "自动投掷: " + String.join(",", roll.faces()));
            } else {
                String skillId = firstMatchedSkill(active);
                ThronePlayer opponent = firstOpponent(active.id());
                if (skillId != null && opponent != null) {
                    SkillResolution resolution = resolveSkill(active.id(), skillId, opponent.id());
                    outcome = new AutoAction(active.id(), "SKILL",
                        resolution.failed() ? "自动结算失败，跳过该技能" : "自动发动【" + skillId + "】");
                } else {
                    advancePhase();
                    outcome = new AutoAction(active.id(), "ADVANCE", "无匹配技能，自动推进阶段");
                }
            }
        } else {
            TurnPhase from = phase();
            advancePhase();
            outcome = new AutoAction(active.id(), "ADVANCE", "自动推进阶段: " + from.name());
        }
        resetDeadline(now);
        return Optional.of(outcome);
    }

    private String firstMatchedSkill(ThronePlayer player) {
        HeroDefinition hero = HeroRegistry.get(player.heroId());
        if (hero == null || diceRoll == null) {
            return null;
        }
        for (SkillDefinition skill : hero.skills()) {
            if (diceEngine.matchPattern(diceRoll.faces(), skill.requiredPattern()).matched()) {
                return skill.id();
            }
        }
        return null;
    }

    /** 公共状态：players 里只有手牌张数，没有手牌内容。 */
    public GameState gameState() {
        Map<String, PlayerPublicState> playerStates = new LinkedHashMap<>();
        players.forEach((pid, player) -> playerStates.put(pid, player.publicState()));
        return new GameState(
            id,
            phase(),
            winnerId() != null ? winnerId() : currentPlayer() == null ? "" : currentPlayer().id(),
            currentTurnIndex + 1,
            Map.copyOf(playerStates),
            List.copyOf(turnOrder),
            diceRoll,
            winnerId(),
            winnerIds,
            List.copyOf(log.size() > ThroneConstants.PUBLIC_LOG_SIZE
                ? log.subList(log.size() - ThroneConstants.PUBLIC_LOG_SIZE, log.size())
                : log)
        );
    }

    /** 按玩家下发：公共状态 + 自己的私有手牌。 */
    public PlayerView playerView(String playerId) {
        ThronePlayer player = players.get(playerId);
        if (player == null) {
            throw new IllegalArgumentException("玩家不在房间内: " + playerId);
        }
        return new PlayerView(playerId, gameState(), player.privateState());
    }

    private void requireActiveTurn(String playerId) {
        if (!started) {
            throw new IllegalStateException("对局尚未开始");
        }
        ThronePlayer current = currentPlayer();
        if (current == null || !current.id().equals(playerId)) {
            throw new IllegalStateException("当前不是该玩家的回合");
        }
    }

    private boolean isAlive(ThronePlayer player) {
        return player != null && player.hp() > 0;
    }

    /** 顺时针找到下一个存活玩家的序位；全员出局时保持原位。 */
    private int nextAliveIndex(int fromIndex) {
        int size = turnOrder.size();
        for (int step = 1; step <= size; step++) {
            int index = (fromIndex + step) % size;
            if (isAlive(players.get(turnOrder.get(index)))) {
                return index;
            }
        }
        return fromIndex;
    }

    /** 对单个受击者结算破甲 / 防御 / 扣血，返回实际伤害。 */
    private int applyAttackToVictim(
        ThronePlayer source,
        ThronePlayer victim,
        int damage,
        boolean unblockable,
        List<String> effects,
        boolean primary
    ) {
        int finalDamage = damage;
        String prefix = primary ? "" : victim.name() + " ";
        int armorBreak = victim.getTokenStacks(TokenType.ARMOR_BREAK);
        if (armorBreak > 0) {
            int extra = armorBreak * 2;
            victim.takeDamage(extra);
            effects.add(prefix + "破甲额外伤害: " + extra);
        }
        if (unblockable) {
            effects.add("不可防御: 跳过格挡");
        } else {
            HeroDefinition victimHero = HeroRegistry.get(victim.heroId());
            DefenseResult defense = skillResolver.resolveDefense(victim, finalDamage, source, victimHero);
            finalDamage = Math.max(0, finalDamage - defense.blocked());
            effects.addAll(defense.effects());
            effects.add(prefix + "自动防御: 格挡" + defense.blocked() + ", 剩余伤害" + finalDamage);
        }
        victim.takeDamage(finalDamage);
        addLog(victim.id(), victim.name(), "受到" + finalDamage + "点伤害", LogType.DEFENSE);
        return finalDamage;
    }

    /** 托管 / 卡牌缺省目标：第一个仍存活的对手。 */
    private ThronePlayer firstOpponent(String playerId) {
        return players.values().stream()
            .filter(p -> isAlive(p) && !p.id().equals(playerId))
            .findFirst().orElse(null);
    }

    private void resolveUpkeep(ThronePlayer player) {
        if (player.hasToken(TokenType.BURN)) {
            player.takeDamage(2);
            addLog(player.id(), player.name(), "灼烧效果: 受到2点伤害", LogType.SYSTEM);
        }
        int mastery = player.getTokenStacks(TokenType.FIRE_MASTERY);
        if (mastery > 0) {
            player.removeToken(TokenType.FIRE_MASTERY, 1);
            addLog(player.id(), player.name(), "火焰专精冷却: 移除1个 (剩余" + (mastery - 1) + ")", LogType.SYSTEM);
        }
        checkGameOver();
    }

    private void addLog(String playerId, String playerName, String message, LogType type) {
        log.add(new GameLogEntry(System.currentTimeMillis(), playerId, playerName, message, type));
        if (log.size() > ThroneConstants.MAX_LOG_SIZE) {
            log.subList(0, log.size() - ThroneConstants.MAX_LOG_SIZE).clear();
        }
    }
}

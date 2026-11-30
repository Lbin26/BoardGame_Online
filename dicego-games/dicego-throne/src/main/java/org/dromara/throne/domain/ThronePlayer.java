package org.dromara.throne.domain;

import org.dromara.throne.config.ThroneConstants;
import org.dromara.throne.enums.TokenType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 玩家可变状态（对应源项目 models/Player.ts）。
 * 不持有 socket / 连接信息——那是 M2 的平台胶水，规则内核只认 playerId。
 */
public class ThronePlayer {
    private final String id;
    private final String name;
    private String heroId;
    private int hp = ThroneConstants.DEFAULT_HP;
    private int maxHp = ThroneConstants.DEFAULT_HP;
    private int cp = ThroneConstants.STARTING_CP;
    private final List<CardInstance> hand = new ArrayList<>();
    private final List<CardInstance> deck = new ArrayList<>();
    private final List<CardInstance> discardPile = new ArrayList<>();
    private final List<ActiveToken> tokens = new ArrayList<>();
    private final List<String> upgrades = new ArrayList<>();
    private final Set<String> wasAttackedByThisTurn = new LinkedHashSet<>();
    private final Random random;
    private boolean disconnected;
    /** 嘲讽施加者：多人局中受 TAUNT 的玩家下一回合只能攻击这个人。 */
    private String tauntSourceId;

    public ThronePlayer(String id, String name) {
        this(id, name, new Random());
    }

    public ThronePlayer(String id, String name, Random random) {
        this.id = id;
        this.name = name;
        this.random = random;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String heroId() {
        return heroId;
    }

    public int hp() {
        return hp;
    }

    public int maxHp() {
        return maxHp;
    }

    public int cp() {
        return cp;
    }

    public List<CardInstance> hand() {
        return hand;
    }

    public List<CardInstance> deck() {
        return deck;
    }

    public List<CardInstance> discardPile() {
        return discardPile;
    }

    public List<ActiveToken> tokens() {
        return tokens;
    }

    public List<String> upgrades() {
        return upgrades;
    }

    public boolean isDisconnected() {
        return disconnected;
    }

    public void setDisconnected(boolean disconnected) {
        this.disconnected = disconnected;
    }

    public String tauntSourceId() {
        return tauntSourceId;
    }

    public void setTauntSourceId(String tauntSourceId) {
        this.tauntSourceId = tauntSourceId;
    }

    public void setHero(String heroId, int maxHp) {
        this.heroId = heroId;
        this.maxHp = maxHp;
        this.hp = maxHp;
    }

    /** 洗牌并抽起始手牌。用注入的 Random 保证测试可复现。 */
    public void initDeck(List<CardInstance> cards, Random random) {
        deck.clear();
        hand.clear();
        discardPile.clear();
        deck.addAll(cards);
        Collections.shuffle(deck, random);
        for (int i = 0; i < ThroneConstants.STARTING_HAND_SIZE; i++) {
            drawCard();
        }
    }

    /** 抽一张牌；牌库空时洗回弃牌堆；手牌满时直接进弃牌堆并返回 false 语义（null）。 */
    public CardInstance drawCard() {
        if (deck.isEmpty()) {
            if (discardPile.isEmpty()) {
                return null;
            }
            deck.addAll(discardPile);
            discardPile.clear();
            Collections.shuffle(deck, random);
        }
        CardInstance card = deck.remove(deck.size() - 1);
        if (hand.size() < ThroneConstants.MAX_HAND_SIZE) {
            hand.add(card);
            return card;
        }
        discardPile.add(card);
        return null;
    }

    public CardInstance removeFromHand(String cardId) {
        for (int i = 0; i < hand.size(); i++) {
            if (hand.get(i).id().equals(cardId)) {
                return hand.remove(i);
            }
        }
        return null;
    }

    public CardInstance discardCard(String cardId) {
        CardInstance card = removeFromHand(cardId);
        if (card != null) {
            discardPile.add(card);
            gainCP(ThroneConstants.CP_PER_DISCARD);
        }
        return card;
    }

    public void gainCP(int amount) {
        cp += amount;
    }

    public boolean spendCP(int amount) {
        if (cp < amount) {
            return false;
        }
        cp -= amount;
        return true;
    }

    public int takeDamage(int amount) {
        int actual = Math.max(0, amount);
        hp = Math.max(0, hp - actual);
        return actual;
    }

    public int heal(int amount) {
        int actual = Math.min(amount, maxHp - hp);
        hp += actual;
        return actual;
    }

    public boolean hasToken(TokenType type) {
        return getTokenStacks(type) > 0;
    }

    public int getTokenStacks(TokenType type) {
        return tokens.stream().filter(t -> t.type() == type).mapToInt(ActiveToken::stacks).findFirst().orElse(0);
    }

    public void addToken(TokenType type, int stacks, int maxStacks) {
        if (stacks <= 0) {
            return;
        }
        for (ActiveToken token : tokens) {
            if (token.type() == type) {
                int capped = Math.min(maxStacks, token.stacks() + stacks);
                tokens.set(tokens.indexOf(token), new ActiveToken(type, capped));
                return;
            }
        }
        tokens.add(new ActiveToken(type, Math.min(stacks, maxStacks)));
    }

    public void removeToken(TokenType type, int stacks) {
        tokens.removeIf(t -> t.type() == type && t.stacks() <= stacks);
        for (int i = 0; i < tokens.size(); i++) {
            ActiveToken token = tokens.get(i);
            if (token.type() == type) {
                tokens.set(i, new ActiveToken(type, Math.max(0, token.stacks() - stacks)));
            }
        }
    }

    public void addUpgrade(String skillId) {
        if (!upgrades.contains(skillId)) {
            upgrades.add(skillId);
        }
    }

    public boolean hasUpgrade(String skillId) {
        return upgrades.contains(skillId);
    }

    public boolean wasAttackedBy(String playerId) {
        return wasAttackedByThisTurn.contains(playerId);
    }

    /** 多人局语义：本回合被任意对手攻击过即触发「被攻击翻倍」类效果。 */
    public boolean wasAttackedByAny() {
        return !wasAttackedByThisTurn.isEmpty();
    }

    public Set<String> attackedByThisTurn() {
        return Set.copyOf(wasAttackedByThisTurn);
    }

    public void markAttackedBy(String playerId) {
        wasAttackedByThisTurn.add(playerId);
    }

    public void clearTurnTracking() {
        wasAttackedByThisTurn.clear();
    }

    public PlayerPublicState publicState() {
        return new PlayerPublicState(id, name, heroId, hp, maxHp, cp, hand.size(), deck.size(),
            discardPile.size(), List.copyOf(tokens), List.copyOf(upgrades), disconnected);
    }

    public PlayerPrivateState privateState() {
        return new PlayerPrivateState(id, name, heroId, hp, maxHp, cp, hand.size(), deck.size(),
            discardPile.size(), List.copyOf(tokens), List.copyOf(upgrades), disconnected, List.copyOf(hand));
    }
}

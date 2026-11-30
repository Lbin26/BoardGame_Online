package org.dromara.throne.manager;

import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.engine.SkillResolution;
import org.dromara.throne.enums.TokenType;
import org.dromara.throne.enums.TurnPhase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** M5：2-4 人混战规则——最后存活者获胜、淘汰轮转、群体技能、嘲讽。 */
class ThroneM5MultiplayerTest {

    /** 面值固定为 5（火法「火魂」），稳定触发燃烧之灵。 */
    private static final Random FIRE_SOUL = new Random() {
        @Override
        public int nextInt(int bound) {
            return bound == 6 ? 4 : super.nextInt(bound);
        }
    };

    private ThroneRoom room(int count, Random random) {
        ThroneRoom room = new ThroneRoom("r" + count, random);
        for (int i = 1; i <= count; i++) {
            room.addPlayer("p" + i, "P" + i);
        }
        for (int i = 1; i <= count; i++) {
            room.selectHero("p" + i, HeroRegistry.FIRE_MAGE);
        }
        room.startGame();
        return room;
    }

    private void toAttackRoll(ThroneRoom room) {
        room.advancePhase();
        room.advancePhase();
        room.advancePhase();
        assertEquals(TurnPhase.ATTACK_ROLL, room.phase());
    }

    @Test
    void threePlayersDoNotEndWhenOnlyOneDies() {
        ThroneRoom room = room(3, new Random(1));
        room.player("p1").takeDamage(999);

        assertNull(room.checkGameOver(), "3 人局死 1 人不应结束");
        assertEquals(TurnPhase.UPKEEP, room.phase());
        assertTrue(room.winnerIds().isEmpty());

        room.player("p2").takeDamage(999);
        Winner winner = room.checkGameOver();
        assertNotNull(winner);
        assertEquals(List.of("p3"), winner.winnerIds());
        assertEquals("p3", winner.winnerId());
    }

    @Test
    void mutualDestructionIsADraw() {
        ThroneRoom room = room(2, new Random(1));
        room.player("p1").takeDamage(999);
        room.player("p2").takeDamage(999);

        Winner winner = room.checkGameOver();
        assertNotNull(winner);
        assertEquals(2, winner.winnerIds().size());
        assertEquals(List.of("p1", "p2"), winner.winnerIds());
    }

    @Test
    void deadPlayerIsSkippedInTurnOrder() {
        ThroneRoom room = room(3, new Random(1));
        String first = room.currentPlayer().id();
        room.player(first).takeDamage(999);

        // 6 次推进恰好走完一回合并切到下一名玩家。
        for (int i = 0; i < 6; i++) {
            room.advancePhase();
        }
        assertNotEquals(first, room.currentPlayer().id(), "出局玩家不应再获得回合");
        assertTrue(room.player(room.currentPlayer().id()).hp() > 0);
        assertFalse(room.gameState().turnOrder().isEmpty());
    }

    @Test
    void areaSkillHitsEveryLivingOpponent() {
        ThroneRoom room = room(3, FIRE_SOUL);
        String active = room.currentPlayer().id();
        List<String> others = room.gameState().players().keySet().stream().filter(id -> !id.equals(active)).toList();
        String primary = others.get(0);
        String secondary = others.get(1);

        toAttackRoll(room);
        room.rollDice(active, null);
        SkillResolution resolution = room.resolveSkill(active, "burning-spirit", primary);

        assertFalse(resolution.failed(), resolution.error());
        // 火法防御不格挡；5 个火魂不触发火焰反击，因此两个目标各掉 5 HP。
        assertEquals(45, room.player(primary).hp());
        assertEquals(45, room.player(secondary).hp(), "群体技能必须命中所有存活对手");
        assertTrue(resolution.result().effects().stream().anyMatch(e -> e.contains("群体技能")));
    }

    @Test
    void areaDamageDoesNotInheritPrimaryTargetWeakness() {
        ThroneRoom room = room(3, FIRE_SOUL);
        String active = room.currentPlayer().id();
        List<String> others = room.gameState().players().keySet().stream().filter(id -> !id.equals(active)).toList();
        String primary = others.get(0);
        String secondary = others.get(1);

        room.player(primary).addToken(TokenType.WEAKNESS, 1, 1);
        toAttackRoll(room);
        room.rollDice(active, null);
        SkillResolution resolution = room.resolveSkill(active, "burning-spirit", primary);

        assertFalse(resolution.failed(), resolution.error());
        assertEquals(2, resolution.result().damage(), "主目标虚弱：5 → 2");
        assertEquals(48, room.player(primary).hp());
        assertEquals(45, room.player(secondary).hp(), "副目标不虚弱，不应继承主目标的减半");
    }

    @Test
    void tauntForcesTargetSelection() {
        ThroneRoom room = room(3, FIRE_SOUL);
        String active = room.currentPlayer().id();
        List<String> others = room.gameState().players().keySet().stream().filter(id -> !id.equals(active)).toList();
        String taunter = others.get(0);
        String victim = others.get(1);

        toAttackRoll(room);
        room.player(active).addToken(TokenType.TAUNT, 1, 1);
        room.player(active).setTauntSourceId(taunter);
        room.rollDice(active, null);

        SkillResolution rejected = room.resolveSkill(active, "burning-spirit", victim);
        assertTrue(rejected.failed());
        assertTrue(rejected.error().contains("嘲讽"));
    }

    @Test
    void twoPlayersCanStartWithoutFillingFourSeats() {
        ThroneMatchRoom match = new ThroneMatchRoom("m", "alice", new Random(1));
        assertEquals(ThroneMatchRoom.SeatResult.SUCCESS, match.takeSeat("alice", 1));
        assertFalse(match.startGame(), "单人不能开局");
        assertEquals(ThroneMatchRoom.SeatResult.SUCCESS, match.takeSeat("bob", 2));

        match.selectHero("alice", HeroRegistry.FIRE_MAGE);
        match.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        assertTrue(match.startGame(), "2 人即可开局，不必等满 4 人");
        assertEquals(4, match.toVO("alice").maxPlayers());
    }
}

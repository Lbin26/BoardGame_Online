package org.dromara.throne.manager;

import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.config.ThroneConstants;
import org.dromara.throne.domain.CardInstance;
import org.dromara.throne.domain.PlayerView;
import org.dromara.throne.engine.CardManager;
import org.dromara.throne.engine.CardUseResult;
import org.dromara.throne.engine.SkillResolution;
import org.dromara.throne.enums.TokenType;
import org.dromara.throne.enums.TurnPhase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ThroneRoomTest {
    private static final Random FIXED_ONE = new Random() {
        @Override
        public int nextInt(int bound) {
            if (bound == 6) {
                return 0;
            }
            if (bound == 2) {
                return 1;
            }
            return super.nextInt(bound);
        }
    };

    private ThroneRoom room(Random random) {
        ThroneRoom room = new ThroneRoom("r1", random);
        room.addPlayer("p1", "火法玩家");
        room.addPlayer("p2", "铁卫玩家");
        room.selectHero("p1", HeroRegistry.FIRE_MAGE);
        room.selectHero("p2", HeroRegistry.IRON_SENTINEL);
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
    void startInitializesHeroesAndSeparatesViews() {
        ThroneRoom room = room(new Random(7));
        assertEquals(50, room.player("p1").hp());
        assertEquals(2, room.player("p1").cp());
        assertEquals(4, room.player("p1").hand().size());
        assertEquals(11, room.player("p1").deck().size());
        assertEquals(TurnPhase.UPKEEP, room.phase());

        PlayerView view = room.playerView("p1");
        assertEquals(4, view.self().hand().size());
        assertEquals(4, view.gameState().players().get("p2").handSize());
        assertEquals(2, view.gameState().players().size());
        assertEquals("p1", view.playerId());
    }

    @Test
    void firstTurnSkipsIncomePhase() {
        ThroneRoom room = room(new Random(7));
        PhaseChange change = room.advancePhase();
        assertEquals(TurnPhase.INCOME, change.phase());
        assertEquals(2, room.player(room.currentPlayer().id()).cp());
        assertTrue(room.gameState().log().stream().anyMatch(e -> e.message().contains("首回合跳过收入阶段")));
    }

    @Test
    void rerollIsLimitedToMaxRerolls() {
        ThroneRoom room = room(new Random(7));
        toAttackRoll(room);
        room.rollDice("p1", null);
        assertEquals(2, room.gameState().diceRoll().rerollsLeft());

        List<Boolean> keepAll = List.of(true, true, true, true, true);
        room.rollDice("p1", keepAll);
        assertEquals(1, room.gameState().diceRoll().rerollsLeft());
        room.rollDice("p1", keepAll);
        assertEquals(0, room.gameState().diceRoll().rerollsLeft());
        assertThrows(IllegalStateException.class, () -> room.rollDice("p1", keepAll));
    }

    @Test
    void skillAutoResolvesDefenseAndMovesToMainTwo() {
        ThroneRoom room = room(FIXED_ONE);
        String active = room.currentPlayer().id();
        toAttackRoll(room);
        room.rollDice(active, null);

        SkillResolution resolution = room.resolveSkill(active, "fireball", "p2");
        assertFalse(resolution.failed());
        assertEquals(10, resolution.result().damage(), "5 个火焰面 × 2");
        assertEquals(40, room.player("p2").hp());
        assertEquals(1, room.player(active).getTokenStacks(TokenType.FIRE_MASTERY));
        assertEquals(TurnPhase.MAIN_2, room.phase());
        assertNull(room.gameState().diceRoll());
    }

    @Test
    void knockdownSkipsAttackWhenCpCannotBePaid() {
        ThroneRoom room = room(FIXED_ONE);
        String active = room.currentPlayer().id();
        room.player(active).spendCP(2);
        room.player(active).addToken(TokenType.KNOCKDOWN, 1, 1);
        toAttackRoll(room);
        room.rollDice(active, null);

        SkillResolution resolution = room.resolveSkill(active, "fireball", "p2");
        assertTrue(resolution.skipped());
        assertEquals(0, room.player(active).getTokenStacks(TokenType.KNOCKDOWN));
        assertEquals(TurnPhase.MAIN_2, room.phase());
        assertNull(room.gameState().diceRoll());
    }

    @Test
    void killingBlowDeclaresWinner() {
        ThroneRoom room = room(FIXED_ONE);
        String active = room.currentPlayer().id();
        room.player("p2").takeDamage(45);
        toAttackRoll(room);
        room.rollDice(active, null);

        room.resolveSkill(active, "fireball", "p2");
        assertEquals(TurnPhase.GAME_OVER, room.phase());
        assertEquals(active, room.checkGameOver().winnerId());
    }

    @Test
    void turnEndClearsWeaknessAndTaunt() {
        ThroneRoom room = room(new Random(7));
        String active = room.currentPlayer().id();
        room.player(active).addToken(TokenType.WEAKNESS, 1, 1);
        room.player(active).addToken(TokenType.TAUNT, 1, 1);

        PhaseChange change = null;
        for (int i = 0; i < 6; i++) {
            change = room.advancePhase();
        }
        assertTrue(change.roundOver());
        assertEquals(0, room.player(active).getTokenStacks(TokenType.WEAKNESS));
        assertEquals(0, room.player(active).getTokenStacks(TokenType.TAUNT));
        assertNotEquals(active, room.currentPlayer().id());
    }

    @Test
    void autoActionWaitsForDeadlineThenAdvancesOnePhase() {
        ThroneRoom room = room(new Random(7));
        long now = System.currentTimeMillis();
        room.resetDeadline(now);

        assertTrue(room.autoAction(now).isEmpty());
        assertTrue(room.autoAction(now + ThroneConstants.ACTION_TIMEOUT_MS - 1).isEmpty());

        var action = room.autoAction(now + ThroneConstants.ACTION_TIMEOUT_MS + 1);
        assertTrue(action.isPresent());
        assertEquals("ADVANCE", action.get().action());
        assertEquals(TurnPhase.INCOME, room.phase());
    }

    @Test
    void expediteDeadlineNeverExtendsIt() {
        ThroneRoom room = room(new Random(7));
        long now = System.currentTimeMillis();
        room.resetDeadline(now);

        room.expediteDeadline(now, ThroneConstants.DISCONNECT_GRACE_MS);
        assertEquals(now + ThroneConstants.DISCONNECT_GRACE_MS, room.actionDeadlineAt());
        room.expediteDeadline(now, ThroneConstants.ACTION_TIMEOUT_MS * 2);
        assertEquals(now + ThroneConstants.DISCONNECT_GRACE_MS, room.actionDeadlineAt(), "提前后不能被后续调用推后");
    }

    @Test
    void playCardAndDiscardGoThroughRoom() {
        ThroneRoom room = room(new Random(7));
        String active = room.currentPlayer().id();
        String defender = active.equals("p1") ? "p2" : "p1";
        CardManager manager = new CardManager();
        CardInstance inferno = manager.createDeck(HeroRegistry.fireMage()).stream()
            .filter(c -> c.defId().equals("fm-inferno"))
            .findFirst()
            .orElseThrow();
        room.player(active).hand().add(inferno);

        CardUseResult played = room.playCard(active, inferno.id(), defender);
        assertTrue(played.success());
        assertEquals(47, room.player(defender).hp());

        CardInstance discard = manager.createDeck(HeroRegistry.fireMage()).get(0);
        room.player(active).hand().add(discard);
        int cpBefore = room.player(active).cp();
        assertTrue(room.discardCard(active, discard.id()).success());
        assertEquals(cpBefore + 1, room.player(active).cp());
    }
}

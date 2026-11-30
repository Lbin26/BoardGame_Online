package org.dromara.throne.service;

import org.dromara.game.common.match.entity.GameMatchEntity;
import org.dromara.game.common.match.entity.GameMatchPlayerEntity;
import org.dromara.game.common.match.mapper.GameMatchMapper;
import org.dromara.game.common.match.mapper.GameMatchPlayerMapper;
import org.dromara.game.common.match.service.GamePlayerStatService;
import org.dromara.throne.config.HeroRegistry;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.dromara.throne.manager.Winner;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/** 战绩适配器单测：验证对局明细三表写入、userId 哨兵与胜负口径。 */
class DbThroneMatchRecorderTest {

    private final GameMatchMapper matchMapper = mock(GameMatchMapper.class);
    private final GameMatchPlayerMapper matchPlayerMapper = mock(GameMatchPlayerMapper.class);
    private final GamePlayerStatService statService = mock(GamePlayerStatService.class);
    private final DbThroneMatchRecorder recorder =
        new DbThroneMatchRecorder(matchMapper, matchPlayerMapper, statService);

    private ThroneMatchRoom startedRoom(String roomId) {
        ThroneMatchRoom room = new ThroneMatchRoom(roomId, "alice");
        room.takeSeat("alice", 1);
        room.takeSeat("bob", 2);
        room.selectHero("alice", HeroRegistry.FIRE_MAGE);
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        room.bindUser("alice", 7L);
        room.bindUser("bob", 9L);
        assertTrue(room.startGame());
        return room;
    }

    @Test
    void recordsMatchAndPlayerRowsWithScore() {
        ThroneMatchRoom room = startedRoom("M4R1");
        room.engine().player("bob").takeDamage(50);
        Winner winner = room.engine().checkGameOver();
        assertNotNull(winner);

        recorder.onFinish(room, winner);

        ArgumentCaptor<GameMatchEntity> matchCaptor = ArgumentCaptor.forClass(GameMatchEntity.class);
        verify(matchMapper).insert(matchCaptor.capture());
        GameMatchEntity match = matchCaptor.getValue();
        assertEquals("dice_throne", match.getGameCode());
        assertEquals("M4R1", match.getRoomNo());
        assertEquals("2", match.getMatchStatus());
        assertEquals("0", match.getDelFlag());
        assertEquals(0L, match.getRandomSeed());
        assertEquals(2, match.getPlayerCount());
        assertEquals(7L, match.getWinnerUserId());
        assertNotNull(match.getStartTime());
        assertNotNull(match.getEndTime());
        assertNotNull(match.getId());

        ArgumentCaptor<GameMatchPlayerEntity> playerCaptor = ArgumentCaptor.forClass(GameMatchPlayerEntity.class);
        verify(matchPlayerMapper, times(2)).insert(playerCaptor.capture());
        List<GameMatchPlayerEntity> rows = playerCaptor.getAllValues();
        assertEquals(7L, rows.get(0).getUserId());
        assertEquals(1, rows.get(0).getRankNo());
        assertEquals("1", rows.get(0).getWinFlag());
        assertEquals(502, rows.get(0).getFinalScore());
        assertEquals(9L, rows.get(1).getUserId());
        assertEquals(2, rows.get(1).getRankNo());
        assertEquals("0", rows.get(1).getWinFlag());
        assertEquals(2, rows.get(1).getFinalScore());

        verify(statService).record(eq(7L), eq(502), eq(true), any(LocalDateTime.class));
        verify(statService).record(eq(9L), eq(2), eq(false), any(LocalDateTime.class));
        verifyNoMoreInteractions(statService);
    }

    @Test
    void guestsUseNegativeSeatSentinelsInMatchPlayers() {
        ThroneMatchRoom room = new ThroneMatchRoom("M4R2", "alice");
        room.takeSeat("alice", 1);
        room.takeSeat("bob", 2);
        room.selectHero("alice", HeroRegistry.FIRE_MAGE);
        room.selectHero("bob", HeroRegistry.IRON_SENTINEL);
        assertTrue(room.startGame());
        room.engine().player("bob").takeDamage(50);
        Winner winner = room.engine().checkGameOver();
        assertNotNull(winner);

        recorder.onFinish(room, winner);

        ArgumentCaptor<GameMatchPlayerEntity> playerCaptor = ArgumentCaptor.forClass(GameMatchPlayerEntity.class);
        verify(matchPlayerMapper, times(2)).insert(playerCaptor.capture());
        assertEquals(-1L, playerCaptor.getAllValues().get(0).getUserId());
        assertEquals(-2L, playerCaptor.getAllValues().get(1).getUserId());
        verify(statService).record(eq(0L), anyInt(), eq(true), any(LocalDateTime.class));
        verify(statService).record(eq(0L), anyInt(), eq(false), any(LocalDateTime.class));
    }

    @Test
    void repeatedFinishDoesNotInsertDuplicatedMatch() {
        ThroneMatchRoom room = startedRoom("M4R3");
        room.engine().player("bob").takeDamage(50);
        Winner winner = room.engine().checkGameOver();
        assertNotNull(winner);

        recorder.onFinish(room, winner);
        recorder.onFinish(room, winner);

        verify(matchMapper, times(1)).insert(any(GameMatchEntity.class));
        verify(matchPlayerMapper, times(2)).insert(any(GameMatchPlayerEntity.class));
    }
}

package org.dromara.throne.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.match.entity.GameMatchEntity;
import org.dromara.game.common.match.entity.GameMatchPlayerEntity;
import org.dromara.game.common.match.mapper.GameMatchMapper;
import org.dromara.game.common.match.mapper.GameMatchPlayerMapper;
import org.dromara.game.common.match.service.GamePlayerStatService;
import org.dromara.throne.domain.GameState;
import org.dromara.throne.domain.ThronePlayer;
import org.dromara.throne.manager.ThroneMatchRoom;
import org.dromara.throne.manager.Winner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 王权投铸战绩落库：终局一次性补写 game_match / game_match_player，并复用公共层
 * {@link GamePlayerStatService} 写 game_player_stat。
 *
 * <p>口径：score = 剩余 HP × 10 + 剩余 CP；胜者 rank=1 记胜，多人局并列胜者都记胜；
 * 游客（userId &lt;= 0）明细用负座位哨兵，聚合由公共服务跳过。只记账不中断对局——
 * 调用侧已做异常兜底且房间层保证结算一次。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DbThroneMatchRecorder implements ThroneMatchRecorder {

    private static final String GAME_CODE = "dice_throne";
    private static final String STATUS_FINISHED = "2";

    private final GameMatchMapper matchMapper;
    private final GameMatchPlayerMapper matchPlayerMapper;
    private final GamePlayerStatService playerStatService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void onFinish(ThroneMatchRoom room, Winner winner) {
        if (room.getMatchId() != null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<String> names = room.playerNames();
        GameState state = room.engine().gameState();

        GameMatchEntity match = new GameMatchEntity();
        match.setId(IdWorker.getId());
        match.setMatchNo("M" + match.getId());
        match.setRoomNo(room.getRoomId());
        match.setGameCode(GAME_CODE);
        match.setPlayerCount(names.size());
        // 王权投铸当前没有可重放的随机种子，按 schema 要求显式填 0。
        match.setRandomSeed(0L);
        match.setSeatOrder(names.stream()
            .map(name -> String.valueOf(room.boundUserIdOf(name)))
            .collect(Collectors.joining(",")));
        match.setMatchStatus(STATUS_FINISHED);
        match.setWinnerUserId(firstWinnerId(room, winner));
        match.setTotalRounds(state == null ? 0 : state.roundNumber());
        match.setStartTime(room.getStartTime() == null ? now : room.getStartTime());
        match.setEndTime(now);
        match.setCreateTime(now);
        match.setDelFlag("0");
        matchMapper.insert(match);
        room.adoptMatchId(match.getId());

        int rank = 1;
        for (String name : names) {
            ThronePlayer player = room.engine().player(name);
            if (player == null) {
                continue;
            }
            int score = player.hp() * 10 + player.cp();
            // 多人局并列获胜时所有胜者都记胜。
            boolean win = winner.winnerIds().contains(name);

            GameMatchPlayerEntity row = new GameMatchPlayerEntity();
            row.setMatchId(match.getId());
            row.setUserId(room.boundUserIdOf(name));
            row.setSeatNo(room.seatOf(name));
            row.setFinalScore(score);
            row.setCardCount(player.hand().size());
            row.setNobleCount(0);
            row.setRankNo(win ? 1 : ++rank);
            row.setWinFlag(win ? "1" : "0");
            row.setQuitFlag("0");
            row.setCreateTime(now);
            row.setDelFlag("0");
            matchPlayerMapper.insert(row);

            Long bound = room.userIdOf(name);
            playerStatService.record(bound == null ? 0L : bound, score, win, now);
        }
        log.info("房间 {} 战绩写入完成: matchNo={}, winners={}, players={}",
            room.getRoomId(), match.getMatchNo(), winner.winnerIds(), names);
    }

    /** 并列获胜时主表 winnerUserId 取座位最靠前的胜者。 */
    private Long firstWinnerId(ThroneMatchRoom room, Winner winner) {
        for (String name : room.playerNames()) {
            if (winner.winnerIds().contains(name)) {
                return room.userIdOf(name);
            }
        }
        return null;
    }
}

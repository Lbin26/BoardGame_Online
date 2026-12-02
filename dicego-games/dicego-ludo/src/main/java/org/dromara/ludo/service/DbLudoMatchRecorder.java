package org.dromara.ludo.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.game.common.match.entity.GameActionLogEntity;
import org.dromara.game.common.match.entity.GameMatchEntity;
import org.dromara.game.common.match.entity.GameMatchPlayerEntity;
import org.dromara.game.common.match.mapper.GameActionLogMapper;
import org.dromara.game.common.match.mapper.GameMatchMapper;
import org.dromara.game.common.match.mapper.GameMatchPlayerMapper;
import org.dromara.game.common.match.service.GamePlayerStatService;
import org.dromara.ludo.engine.LudoBoard;
import org.dromara.ludo.manager.LudoRoom;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 飞行棋对局落库：复用全游戏共用的 game_match / game_match_player / game_action_log。
 *
 * <p>onStart / onFinish 多行写，@Transactional 保证原子；onAction 单行追加。
 * 房间侧 try/catch 兜底：DB 异常只记日志，绝不中断对局。
 * 字段口径：final_score 存完成棋子数，total_rounds 存成功动作数。
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class DbLudoMatchRecorder implements LudoMatchRecorder {

    private static final String GAME_CODE = "ludo";

    /** 对局状态（0初始化 1进行中 2已结束） */
    private static final String STATUS_PLAYING = "1";
    private static final String STATUS_FINISHED = "2";

    private final GameMatchMapper matchMapper;
    private final GameMatchPlayerMapper matchPlayerMapper;
    private final GameActionLogMapper actionLogMapper;
    private final GamePlayerStatService playerStatService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void onStart(LudoRoom room, long seed, int playerCount, List<LudoPlayerRef> players) {
        LocalDateTime now = LocalDateTime.now();
        GameMatchEntity match = new GameMatchEntity();
        match.setMatchNo("M" + IdWorker.getIdStr());
        match.setRoomNo(room.getRoomId());
        match.setGameCode(GAME_CODE);
        match.setPlayerCount(playerCount);
        match.setRandomSeed(seed);
        match.setSeatOrder(players.stream().map(p -> String.valueOf(p.userId())).collect(Collectors.joining(",")));
        match.setMatchStatus(STATUS_PLAYING);
        match.setStartTime(now);
        match.setCreateTime(now);
        matchMapper.insert(match);

        for (LudoPlayerRef p : players) {
            GameMatchPlayerEntity row = new GameMatchPlayerEntity();
            row.setMatchId(match.getId());
            row.setUserId(p.userId());
            row.setSeatNo(p.seatNo());
            row.setFinalScore(0);
            row.setCardCount(0);
            row.setNobleCount(0);
            row.setRankNo(0);
            row.setWinFlag("0");
            row.setQuitFlag("0");
            row.setCreateTime(now);
            matchPlayerMapper.insert(row);
        }
        room.adoptMatchId(match.getId());
        log.info("房间 {} 开局落库: matchNo={}, seed={}, players={}",
            room.getRoomId(), match.getMatchNo(), seed, playerCount);
    }

    @Override
    public void onAction(LudoRoom room, LudoActionLogBO bo) {
        GameActionLogEntity row = new GameActionLogEntity();
        row.setMatchId(bo.matchId());
        row.setRoundNo(bo.roundNo());
        row.setSeatNo(bo.seatNo());
        row.setUserId(bo.userId());
        row.setActionId(bo.actionId());
        row.setActionType(bo.actionType());
        row.setActionParams(bo.paramsJson());
        row.setStateVersion(bo.stateVersion());
        row.setExecuteTime(LocalDateTime.now());
        actionLogMapper.insert(row);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void onFinish(LudoRoom room, List<LudoBoard.Rank> rankings) {
        Long matchId = room.getMatchId();
        if (matchId == null || rankings.isEmpty()) {
            log.warn("房间 {} 终局落库跳过: matchId={}", room.getRoomId(), matchId);
            return;
        }
        LocalDateTime now = LocalDateTime.now();

        LudoBoard.Rank champion = rankings.get(0);
        GameMatchEntity match = new GameMatchEntity();
        match.setId(matchId);
        match.setMatchStatus(STATUS_FINISHED);
        match.setWinnerUserId(room.boundUserIdOf(room.nameOfSeat(champion.seatNo())));
        match.setTotalRounds(room.getActionCount());
        match.setEndTime(now);
        matchMapper.updateById(match);

        for (int i = 0; i < rankings.size(); i++) {
            LudoBoard.Rank r = rankings.get(i);
            int score = r.finishedCount();
            matchPlayerMapper.update(null, new LambdaUpdateWrapper<GameMatchPlayerEntity>()
                .eq(GameMatchPlayerEntity::getMatchId, matchId)
                .eq(GameMatchPlayerEntity::getSeatNo, r.seatNo())
                .set(GameMatchPlayerEntity::getFinalScore, score)
                .set(GameMatchPlayerEntity::getCardCount, score)
                .set(GameMatchPlayerEntity::getNobleCount, 0)
                .set(GameMatchPlayerEntity::getRankNo, i + 1)
                .set(GameMatchPlayerEntity::getWinFlag, i == 0 ? "1" : "0"));
            playerStatService.record(room.boundUserIdOf(room.nameOfSeat(r.seatNo())), score, i == 0, now);
        }
        log.info("房间 {} 终局落库: matchId={}, 胜者座位={}, 动作 {} 次",
            room.getRoomId(), matchId, champion.seatNo(), room.getActionCount());
    }
}

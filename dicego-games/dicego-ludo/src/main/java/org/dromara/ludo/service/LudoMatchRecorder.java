package org.dromara.ludo.service;

import org.dromara.ludo.engine.LudoBoard;
import org.dromara.ludo.manager.LudoRoom;

import java.util.List;

/**
 * 对局落库记录器：开局写 match + 全员行，行动写 action_log，终局写名次。
 *
 * <p>实现必须自担异常（或由房间侧兜底捕获）：落库失败不得影响对局进行。
 */
public interface LudoMatchRecorder {

    /** 开局：写 game_match（进行中）+ game_match_player 全员初始行，并向房间回填 matchId。 */
    void onStart(LudoRoom room, long seed, int playerCount, List<LudoPlayerRef> players);

    /** 掷骰/选棋结算成功：写 game_action_log 一行（只追加）。 */
    void onAction(LudoRoom room, LudoActionLogBO log);

    /** 终局：更新 game_match（状态/胜者/动作数）与 game_match_player（完成数/名次）。 */
    void onFinish(LudoRoom room, List<LudoBoard.Rank> rankings);

    /** 空实现：单测与无 DB 场景（房间默认使用）。 */
    LudoMatchRecorder NOOP = new LudoMatchRecorder() {
        @Override
        public void onStart(LudoRoom room, long seed, int playerCount, List<LudoPlayerRef> players) {
        }

        @Override
        public void onAction(LudoRoom room, LudoActionLogBO log) {
        }

        @Override
        public void onFinish(LudoRoom room, List<LudoBoard.Rank> rankings) {
        }
    };
}

package org.dromara.ek.service;

import org.dromara.ek.engine.EKBoard;
import org.dromara.ek.manager.EKRoom;

import java.util.List;

/** 爆炸猫对局落库记录器：开局写 match + 全员行，行动写 action_log，终局写名次。 */
public interface EKMatchRecorder {

    void onStart(EKRoom room, long seed, int playerCount, List<EKPlayerRef> players);

    void onAction(EKRoom room, EKActionLogBO log);

    void onFinish(EKRoom room, List<EKBoard.Rank> rankings);

    /** 空实现：单测与无 DB 场景。 */
    EKMatchRecorder NOOP = new EKMatchRecorder() {
        @Override
        public void onStart(EKRoom room, long seed, int playerCount, List<EKPlayerRef> players) {
        }

        @Override
        public void onAction(EKRoom room, EKActionLogBO log) {
        }

        @Override
        public void onFinish(EKRoom room, List<EKBoard.Rank> rankings) {
        }
    };
}

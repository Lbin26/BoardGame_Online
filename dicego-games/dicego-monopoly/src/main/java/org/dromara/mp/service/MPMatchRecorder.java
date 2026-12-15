package org.dromara.mp.service;

import org.dromara.mp.engine.MPBoard;
import org.dromara.mp.manager.MPRoom;

import java.util.List;

/** 大富翁对局落库记录器：开局写 match + 全员行，行动写 action_log，终局写名次。 */
public interface MPMatchRecorder {

    void onStart(MPRoom room, long seed, int playerCount, List<MPPlayerRef> players);

    void onAction(MPRoom room, MPActionLogBO log);

    void onFinish(MPRoom room, List<MPBoard.Rank> rankings);

    /** 空实现：单测与无 DB 场景。 */
    MPMatchRecorder NOOP = new MPMatchRecorder() {
        @Override
        public void onStart(MPRoom room, long seed, int playerCount, List<MPPlayerRef> players) {
        }

        @Override
        public void onAction(MPRoom room, MPActionLogBO log) {
        }

        @Override
        public void onFinish(MPRoom room, List<MPBoard.Rank> rankings) {
        }
    };
}

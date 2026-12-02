package org.dromara.uno.service;

import org.dromara.uno.engine.UnoBoard;
import org.dromara.uno.manager.UnoRoom;

import java.util.List;

/**
 * UNO 对局落库记录器：开局写 match + 全员行，行动写 action_log，终局写名次。
 * 落库失败由房间侧 try/catch 兜底，绝不影响对局。
 */
public interface UnoMatchRecorder {

    void onStart(UnoRoom room, long seed, int playerCount, List<UnoPlayerRef> players);

    void onAction(UnoRoom room, UnoActionLogBO log);

    void onFinish(UnoRoom room, List<UnoBoard.Rank> rankings);

    /** 空实现：单测与无 DB 场景（房间默认使用）。 */
    UnoMatchRecorder NOOP = new UnoMatchRecorder() {
        @Override
        public void onStart(UnoRoom room, long seed, int playerCount, List<UnoPlayerRef> players) {
        }

        @Override
        public void onAction(UnoRoom room, UnoActionLogBO log) {
        }

        @Override
        public void onFinish(UnoRoom room, List<UnoBoard.Rank> rankings) {
        }
    };
}

package org.dromara.root.service;

import org.dromara.root.engine.RootEngine;
import org.dromara.root.manager.RootRoom;

import java.util.List;

/**
 * 茂林源记对局落库：开局写 match + 全员行，行动写 action_log，终局写名次与汇总战绩。
 *
 * <p>实现自担异常，房间侧另有 try/catch 兜底：DB 失败不得中断对局。
 */
public interface RootMatchRecorder {

    void onStart(RootRoom room, long seed, int playerCount, List<RootPlayerRef> players);

    void onAction(RootRoom room, RootActionLogBO log);

    void onFinish(RootRoom room, List<RootEngine.Ranking> rankings);

    /** 单测与无 DB 场景 */
    RootMatchRecorder NOOP = new RootMatchRecorder() {
        @Override
        public void onStart(RootRoom room, long seed, int playerCount, List<RootPlayerRef> players) {
        }

        @Override
        public void onAction(RootRoom room, RootActionLogBO log) {
        }

        @Override
        public void onFinish(RootRoom room, List<RootEngine.Ranking> rankings) {
        }
    };
}

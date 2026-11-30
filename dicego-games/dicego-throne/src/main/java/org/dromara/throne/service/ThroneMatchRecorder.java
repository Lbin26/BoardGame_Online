package org.dromara.throne.service;

import org.dromara.throne.manager.ThroneMatchRoom;
import org.dromara.throne.manager.Winner;

/**
 * 王权投铸战绩落库扩展点。规则内核不认识它，只有协议层在终局时调用一次。
 * 具体 DB 实现可替换（内存假实现便于单测），异常由调用方兜底，不影响对局结束消息。
 */
public interface ThroneMatchRecorder {
    void onFinish(ThroneMatchRoom room, Winner winner);
}

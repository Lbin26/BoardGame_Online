package org.dromara.throne.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 王权投铸协议消息类型。wire 值统一用 enum name() 的大写形式。 */
public enum ThroneMessageType {
    // ---- 上行 ----
    SELECT_HERO,
    START_GAME,
    ROLL_DICE,
    PREVIEW_SKILL,
    DECLARE_SKILL,
    PLAY_CARD,
    DISCARD_CARD,
    ADVANCE_PHASE,

    // ---- 下行 ----
    STATE_SYNC,
    GAME_START,
    DICE_RESULT,
    SKILL_PREVIEW,
    SKILL_RESULT,
    CARD_RESULT,
    PHASE_CHANGED,
    /** 断线/AFK/长时间未操作后由服务端代执行一步，payload 为 AutoAction。 */
    AUTO_ACTION,
    GAME_OVER,
    ACTION_REJECT;

    @JsonCreator
    public static ThroneMessageType from(String value) {
        return value == null ? null : valueOf(value.toUpperCase(java.util.Locale.ROOT));
    }
}

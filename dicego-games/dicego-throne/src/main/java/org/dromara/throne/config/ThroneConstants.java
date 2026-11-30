package org.dromara.throne.config;

/** 与源项目 shared/constants.ts 对齐的规则常量。 */
public final class ThroneConstants {
    public static final int DEFAULT_HP = 50;
    public static final int STARTING_CP = 2;
    public static final int STARTING_HAND_SIZE = 4;
    public static final int MAX_HAND_SIZE = 6;
    public static final int DICE_COUNT = 5;
    public static final int MAX_REROLLS = 2;
    public static final int DEFENSE_DICE_COUNT = 2;
    public static final int CP_PER_DISCARD = 1;
    public static final int MAX_LOG_SIZE = 100;
    public static final int PUBLIC_LOG_SIZE = 30;

    /** 正常行动倒计时；断线/AFK 时由适配层提前到 DISCONNECT_GRACE_MS。 */
    public static final long ACTION_TIMEOUT_MS = 20_000L;
    public static final long DISCONNECT_GRACE_MS = 5_000L;

    private ThroneConstants() {
    }
}

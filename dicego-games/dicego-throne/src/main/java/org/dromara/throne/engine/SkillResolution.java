package org.dromara.throne.engine;

/** 房间层技能调用结果：错误 / 跳过 / 正常结算三态。 */
public record SkillResolution(String error, boolean skipped, SkillResult result) {
    public static SkillResolution fail(String error) {
        return new SkillResolution(error, false, null);
    }

    public static SkillResolution skip() {
        return new SkillResolution(null, true, null);
    }

    public static SkillResolution ok(SkillResult result) {
        return new SkillResolution(null, false, result);
    }

    public boolean failed() {
        return error != null;
    }
}

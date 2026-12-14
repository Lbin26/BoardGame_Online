/**
 * 平衡红旗自动提示：把模拟结果映射为 `.claude/skills/design-boardgame/references/design-rubric.md`
 * 中可自动取证的条目（资源卡死 / 先手优势 / 随机性淹没 / 人数缩放等）。
 * 纯函数、无时间戳，CLI 报告与网页 API 共用同一口径。
 */
const isObj = (v) => typeof v === 'object' && v !== null && !Array.isArray(v);
const num = (v) => (typeof v === 'number' && Number.isFinite(v) ? v : null);
const arr = (v) => (Array.isArray(v) ? v : []);
const pct = (v) => `${(v * 100).toFixed(1)}%`;
function median(values) {
    if (values.length === 0)
        return 0;
    const s = [...values].sort((a, b) => a - b);
    const mid = Math.floor(s.length / 2);
    return s.length % 2 === 0 ? (s[mid - 1] + s[mid]) / 2 : s[mid];
}
/** 非有限数值一律红旗（如 cards 目标牌数为 0 导致 expectedDrawsToFirst = Infinity） */
function nonFiniteFlag(result) {
    for (const [k, v] of Object.entries(result)) {
        if (typeof v === 'number' && !Number.isFinite(v)) {
            return [{ level: 'red', title: '结果含非有限数值', detail: `${k} = ${String(v)}，无法作为平衡证据` }];
        }
    }
    return [];
}
function economyFlags(result) {
    const flags = [];
    const noSink = arr(result.noSink).filter(v => typeof v === 'string');
    if (noSink.length > 0) {
        flags.push({
            level: 'red', title: '资源卡死风险', rubric: '7. 资源卡死',
            detail: `${noSink.join('、')} 有产出但无消耗口（noSink），长期会通胀或失去意义`,
        });
    }
    if (result.stalled === true) {
        flags.push({
            level: 'red', title: '策略中途停摆', rubric: '7. 资源卡死',
            detail: `第 ${String(result.stallFromTurn ?? '?')} 回合起连续无行动可负担（stalled）`,
        });
    }
    if (isObj(result.netFlow)) {
        const flows = Object.values(result.netFlow).map(num).filter((v) => v !== null && v > 0);
        const maxFlow = flows.length > 0 ? Math.max(...flows) : 0;
        // 与「其余」资源的净流入中位数比较，避免自己参与中位数抬高阈值
        const rest = flows.filter(v => v !== maxFlow);
        const mid = median(rest);
        if (rest.length > 0 && mid > 0 && maxFlow > 2 * mid) {
            flags.push({
                level: 'amber', title: '资源净流入失衡', rubric: '1. 滚雪球',
                detail: `资源净流入最高 ${maxFlow.toFixed(2)}，超过其余资源中位数 ${mid.toFixed(2)} 的两倍`,
            });
        }
    }
    return flags;
}
function diceFlags(result) {
    const flags = [];
    const exact = isObj(result.exact) ? result.exact : {};
    const mc = isObj(result.mc) ? result.mc : {};
    const p = num(exact.probability);
    const mcP = num(mc.probability);
    if (p !== null && (p >= 0.97 || p <= 0.03)) {
        flags.push({
            level: 'amber', title: '判定阈值过于极端', rubric: '8. 随机性淹没决策',
            detail: `精确命中概率 ${pct(p)}，几乎必然或几乎不可能——判定缺乏区分度`,
        });
    }
    if (p !== null && mcP !== null && Math.abs(p - mcP) > 0.03) {
        flags.push({
            level: 'amber', title: '蒙特卡洛与精确值偏离',
            detail: `MC ${pct(mcP)} vs 精确 ${pct(p)}，偏差超过 3 个百分点，请核对种子/局数`,
        });
    }
    return flags;
}
function cardsFlags(result) {
    const p = num(result.probability);
    if (p === null || (p < 0.97 && p > 0.03))
        return [];
    return [{
            level: 'amber', title: '抽卡判定过于极端', rubric: '8. 随机性淹没决策',
            detail: `命中概率 ${pct(p)}，抽卡结果几乎固定`,
        }];
}
function conflictFlags(result) {
    const flags = [];
    const a = num(result.attackerWinRate);
    const d = num(result.defenderWinRate);
    if (a !== null && d !== null && Math.abs(a - d) > 0.15) {
        flags.push({
            level: 'red', title: '阵营胜率失衡', rubric: '3. 先手优势',
            detail: `攻方 ${pct(a)} vs 守方 ${pct(d)}，对称配置下应接近 50/50`,
        });
    }
    const draw = num(result.drawRate);
    if (draw !== null && draw > 0.35) {
        flags.push({ level: 'amber', title: '平局率偏高', detail: `平局 ${pct(draw)}，超时/双亡占比过高会稀释决策反馈` });
    }
    const rounds = num(result.meanRounds);
    if (rounds !== null && rounds > 60) {
        flags.push({ level: 'amber', title: '战斗轮数过长', detail: `平均 ${rounds.toFixed(1)} 轮，单场对抗拖沓` });
    }
    return flags;
}
function scoringFlags(result) {
    const flags = [];
    const rates = arr(result.winRates).map(num).filter((v) => v !== null);
    if (rates.length >= 2 && Math.max(...rates) - Math.min(...rates) > 0.12) {
        flags.push({
            level: 'red', title: '座位优势', rubric: '3. 先手优势',
            detail: `座位胜率区间 ${pct(Math.min(...rates))}–${pct(Math.max(...rates))}，差 ${pct(Math.max(...rates) - Math.min(...rates))}`,
        });
    }
    const shares = arr(result.sourceShare).map(s => (isObj(s) ? num(s.share) : null)).filter((v) => v !== null);
    if (shares.length > 0 && Math.max(...shares) > 0.6) {
        flags.push({
            level: 'amber', title: '计分单点依赖', rubric: '5. 分析瘫痪',
            detail: `单一来源贡献 ${pct(Math.max(...shares))} 的总 VP，策略空间可能被压缩`,
        });
    }
    return flags;
}
function handFlags(result) {
    const flags = [];
    const rates = arr(result.targetRates)
        .map(t => (isObj(t) ? { key: String(t.key ?? '?'), rate: num(t.rate) } : null))
        .filter((t) => t !== null && t.rate !== null);
    const unreachable = rates.filter(t => t.rate < 0.05);
    if (unreachable.length > 0) {
        flags.push({
            level: 'red', title: '手牌目标几乎不可达', rubric: '6. 人数缩放',
            detail: unreachable.map(t => `${t.key} ${pct(t.rate)}`).join('、'),
        });
    }
    if (rates.length >= 2) {
        const spread = Math.max(...rates.map(t => t.rate)) - Math.min(...rates.map(t => t.rate));
        if (spread > 0.3) {
            flags.push({
                level: 'amber', title: '手牌目标完成率失衡', rubric: '6. 人数缩放',
                detail: `目标完成率极差 ${pct(spread)}，部分组合形同虚设`,
            });
        }
    }
    const any = num(result.anyRate);
    if (any !== null && any > 0.97) {
        flags.push({ level: 'amber', title: '手牌目标几乎必达成', detail: `至少完成一个目标的概率 ${pct(any)}，抽取决策失去张力` });
    }
    return flags;
}
/** 单次模拟结果 → 红旗列表（红在前、黄在后；同级别保持检出顺序） */
export function detectBalanceFlags(sim, result) {
    const flags = [...nonFiniteFlag(result)];
    switch (sim) {
        case 'economy':
            flags.push(...economyFlags(result));
            break;
        case 'dice':
            flags.push(...diceFlags(result));
            break;
        case 'cards':
            flags.push(...cardsFlags(result));
            break;
        case 'conflict':
            flags.push(...conflictFlags(result));
            break;
        case 'scoring':
            flags.push(...scoringFlags(result));
            break;
        case 'hand':
            flags.push(...handFlags(result));
            break;
    }
    return flags.sort((a, b) => (a.level === b.level ? 0 : a.level === 'red' ? -1 : 1));
}
/** 扫描结果里挑一个可比指标（与前端图表取数口径一致） */
const METRIC_PATHS = [
    'exact.probability', 'attackerWinRate', 'probability', 'totalVp',
    'mean', 'meanCompleted', 'anyRate', 'expectedCount',
];
export function resultMetric(result) {
    for (const path of METRIC_PATHS) {
        const [head, tail] = path.split('.');
        const v = tail === undefined ? result[head] : isObj(result[head]) ? result[head][tail] : undefined;
        const n = num(v);
        if (n !== null)
            return n;
    }
    return null;
}
/** 参数扫描 → 红旗：跨取值阈值敏感 + 多次出现的单项红旗 */
export function detectSweepFlags(sim, rows) {
    const flags = [];
    const values = rows.map(r => resultMetric(r.result)).filter((v) => v !== null);
    if (values.length >= 2) {
        const min = Math.min(...values);
        const max = Math.max(...values);
        if (max - min > 0.3 && min < 0.5 && max > 0.5) {
            flags.push({
                level: 'amber', title: '参数跨越关键阈值', rubric: '8. 随机性淹没决策',
                detail: `扫描区间内指标从 ${min.toFixed(3)} 升到 ${max.toFixed(3)}，跨过 0.5，胜负可能对参数高度敏感`,
            });
        }
    }
    const byTitle = new Map();
    for (const row of rows) {
        for (const flag of detectBalanceFlags(sim, row.result)) {
            const prev = byTitle.get(flag.title);
            if (prev)
                prev.count++;
            else
                byTitle.set(flag.title, { flag, count: 1 });
        }
    }
    for (const { flag, count } of byTitle.values()) {
        flags.push({
            ...flag,
            level: flag.level === 'red' && count > 1 ? 'red' : 'amber',
            detail: `在 ${count}/${rows.length} 个扫描取值上出现：${flag.detail}`,
        });
    }
    return flags.sort((a, b) => (a.level === b.level ? 0 : a.level === 'red' ? -1 : 1));
}

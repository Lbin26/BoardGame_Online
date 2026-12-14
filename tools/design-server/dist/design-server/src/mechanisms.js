/**
 * 把词汇表里的 experiences/zones/aliases 合并到五要素档案。
 * 五要素仍以 mechanisms.md 为权威，体验词/分区以 mechanisms.yaml 为权威（单一事实来源）。
 * 按 key 对齐；词汇表缺项时退回空数组，保证前端检索字段恒为数组。
 */
export function attachVocabulary(details, entries) {
    const byKey = new Map(entries.map(e => [e.key, e]));
    return details.map(d => {
        const e = byKey.get(d.key);
        return {
            ...d,
            experiences: e?.experiences ?? [],
            zones: e?.zones ?? [],
            aliases: e?.aliases ?? [],
        };
    });
}
const ELEMENT_KEYS = ['说明', '代表作', '设计旋钮', '常见坑', '常见组合'];
export function parseMechanismsMd(text) {
    const out = [];
    let zone = '';
    let cur;
    for (const line of text.split(/\r?\n/)) {
        const h3 = /^### ([a-z0-9-]+) · (.+?) \((.+)\)\s*$/.exec(line);
        if (h3) {
            cur = {
                key: h3[1], name: h3[2], nameEn: h3[3], zone,
                elements: { '说明': '', '代表作': '', '设计旋钮': '', '常见坑': '', '常见组合': '' },
            };
            out.push(cur);
            continue;
        }
        const h2 = /^## (?!#)(.+)$/.exec(line);
        if (h2) {
            zone = h2[1].trim();
            continue;
        }
        const el = /^- (说明|代表作|设计旋钮|常见坑|常见组合)：(.*)$/.exec(line);
        if (el && cur)
            cur.elements[el[1]] = el[2].trim();
    }
    if (out.length === 0)
        throw new Error('机制库为空或格式不符（须为 ### key · 中文名 (English)）');
    for (const m of out) {
        const missing = ELEMENT_KEYS.filter(k => !m.elements[k]);
        if (missing.length > 0)
            throw new Error(`机制 ${m.key} 缺少要素: ${missing.join(', ')}`);
    }
    return out;
}

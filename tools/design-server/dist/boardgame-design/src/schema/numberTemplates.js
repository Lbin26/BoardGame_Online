/** 数值模板：从 data/number-templates.yaml 读取，按机制 key 选骨架 */
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { parse } from 'yaml';
/** 读包内 data/number-templates.yaml（相对模块定位，cwd 无关） */
export function loadTemplates() {
    const p = fileURLToPath(new URL('../../data/number-templates.yaml', import.meta.url));
    return parse(readFileSync(p, 'utf-8'));
}
/** 按机制 key 顺序取第一个有映射的模板；无映射回退 generic */
export function pickTemplate(book, mechanismKeys) {
    for (const k of mechanismKeys) {
        const name = book.mechanismMap[k];
        if (name && book.templates[name])
            return { name, template: book.templates[name] };
    }
    return { name: 'generic', template: book.templates.generic };
}

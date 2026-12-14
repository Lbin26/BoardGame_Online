import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessage, ElSelect } from 'element-plus'

import Design from '@/views/design/index.vue'

const mocks = vi.hoisted(() => ({
  push: vi.fn(),
  api: {
    getSamples: vi.fn(),
    getMechanisms: vi.fn(),
    validateGame: vi.fn(),
    runSim: vi.fn(),
    runSweep: vi.fn(),
    remixGame: vi.fn(),
  },
  designerApi: {
    saveDraft: vi.fn(),
    listDrafts: vi.fn(),
    getDraft: vi.fn(),
    deleteDraft: vi.fn(),
  },
}))

vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }) }))
vi.mock('@/api/design', () => mocks.api)
vi.mock('@/api/designer', () => mocks.designerApi)

enableAutoUnmount(afterEach)

const SAMPLE_NAMES = ['璀璨宝石', '工业革命：伯明翰', '王权骰铸', '中国象棋', '围棋', '五子棋', '阿瓦隆']
const SAMPLE_KEYS = ['splendor', 'brass', 'diceThrone', 'xiangqi', 'go', 'gomoku', 'avalon']

function sampleEntries() {
  return SAMPLE_KEYS.map((key, i) => ({
    key,
    text: `meta:\n  key: ${key}\n  name: ${SAMPLE_NAMES[i]}\n`,
    doc: {
      // 前 2 款 card、第 3~4 款 narrative、其余 abstract，便于验证分区筛选
      meta: { key, name: SAMPLE_NAMES[i], zone: i < 2 ? 'card' : i < 4 ? 'narrative' : 'abstract' },
      mechanisms: ['engine-building'],
      analysis: {
        confidence: 'medium',
        whyFun: `乐趣-${key}`,
        remixable: [`可借鉴-${key}`],
        pitfalls: `坑-${key}`,
        sources: [{ title: '自身知识推理' }],
      },
    },
  }))
}

const MECHS = [
  { key: 'worker-placement', name: '工人放置', nameEn: 'Worker Placement', zone: '行动结构', elements: { 说明: '放置工人抢占行动位', 代表作: ' Agricola', 设计旋钮: '行动位数量', 常见坑: '先手优势', 常见组合: '引擎构建' }, experiences: ['占位', '抢位', '派工人'], zones: ['strategy'], aliases: [] },
  { key: 'deck-building', name: '牌库构筑', nameEn: 'Deck Building', zone: '卡牌', elements: { 说明: '局内构筑牌库', 代表作: 'Dominion', 设计旋钮: '购买力曲线', 常见坑: '滚雪球', 常见组合: '池抽' }, experiences: ['构筑牌库', '抽牌', '成长'], zones: ['card'], aliases: [] },
]

function mountDesign() {
  return mount(Design, { global: { plugins: [ElementPlus] } })
}

async function switchTab(wrapper: ReturnType<typeof mountDesign>, label: string) {
  const tab = wrapper.findAll('.el-tabs__item').find((t) => t.text().includes(label))
  await tab!.trigger('click')
  await flushPromises()
}

function buttonByText(wrapper: ReturnType<typeof mountDesign>, text: string) {
  return wrapper.findAll('button').find((b) => b.text().trim() === text)
}

/** jsdom 的 Blob 无 .text()，用 FileReader 读内容 */
function blobText(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const r = new FileReader()
    r.onload = () => resolve(r.result as string)
    r.onerror = () => reject(r.error)
    r.readAsText(blob)
  })
}

let createObjectURL: ReturnType<typeof vi.fn>
let anchorClick: ReturnType<typeof vi.spyOn>

beforeEach(() => {
  vi.clearAllMocks()
  mocks.api.getSamples.mockResolvedValue(sampleEntries())
  mocks.api.getMechanisms.mockResolvedValue(MECHS)
  mocks.designerApi.listDrafts.mockResolvedValue([])
  mocks.designerApi.saveDraft.mockResolvedValue(7)
  mocks.designerApi.getDraft.mockResolvedValue(null)
  // jsdom 无 Blob URL 实现；anchor 点击会触发未实现的导航，一并桩掉
  createObjectURL = vi.fn(() => 'blob:mock')
  vi.stubGlobal('URL', Object.assign(URL, { createObjectURL, revokeObjectURL: vi.fn() }))
  anchorClick = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
})

afterEach(() => {
  vi.unstubAllGlobals()
  anchorClick.mockRestore()
})

describe('design 工作台', () => {
  it('渲染七页签（含对话设计）与对话式提示；样本卡片名可见', async () => {
    const w = mountDesign()
    await flushPromises()
    const tabs = w.findAll('.el-tabs__item').map((t) => t.text())
    expect(tabs.some((t) => t.includes('对话设计'))).toBe(true)
    expect(tabs.some((t) => t.includes('关键词重组'))).toBe(true)
    expect(tabs.some((t) => t.includes('样本库'))).toBe(true)
    expect(tabs.some((t) => t.includes('机制库'))).toBe(true)
    expect(tabs.some((t) => t.includes('模拟工作台'))).toBe(true)
    expect(w.text()).toContain('对话式设计（7 阶段带确认点）')
    expect(w.findAll('.sample-card')).toHaveLength(7)
    expect(w.text()).toContain('璀璨宝石')
  })

  it('返回大厅按钮跳回大厅', async () => {
    const w = mountDesign()
    await flushPromises()
    const back = w.findAll('button').find((b) => b.text().includes('返回大厅'))
    expect(back).toBeDefined()
    await back!.trigger('click')
    expect(mocks.push).toHaveBeenCalledWith('/lobby')
  })

  it('机制搜索按 key/name/nameEn 过滤', async () => {
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '机制库')
    expect(w.findAll('.mech-item')).toHaveLength(2)
    await w.find('.mech-search input').setValue('工人')
    expect(w.findAll('.mech-item')).toHaveLength(1)
    expect(w.find('.mech-item').text()).toContain('工人放置')
    await w.find('.mech-search input').setValue('Deck Building')
    expect(w.findAll('.mech-item')).toHaveLength(1)
    expect(w.find('.mech-item').text()).toContain('牌库构筑')
  })

  it('关键词重组：拆分输入 → 调 API → 展示命中机制/模板/草案', async () => {
    mocks.api.remixGame.mockResolvedValue({
      text: 'schemaVersion: 1\nmeta:\n  key: betrayRace\n',
      matched: [{ key: 'hidden-roles', name: '隐藏身份', via: ['背叛'] }],
      templateName: 'hidden-info',
      templateLabel: '有限信息/推理',
      configText: '# 非平衡结论\ngame: betrayRace.yaml\nsim: economy\n',
      warnings: ['数值模板「有限信息/推理」仅为起点'],
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '关键词重组')
    await w.find('.input-row input').setValue('背叛 竞速，有限信息')
    await buttonByText(w, '生成草案')!.trigger('click')
    await flushPromises()
    expect(mocks.api.remixGame).toHaveBeenCalledWith(['背叛', '竞速', '有限信息'], undefined)
    expect(w.text()).toContain('隐藏身份（背叛）')
    expect(w.text()).toContain('数值模板：有限信息/推理 · hidden-info')
    expect(w.find('.draft').text()).toContain('schemaVersion: 1')
  })

  it('标签重组 → 送入工作台：自动切页签、填充双编辑器、显示来源并直接跑模拟', async () => {
    const draftText = 'schemaVersion: 1\nmeta:\n  key: betrayRace\nsubsystems:\n  economy: {}\n'
    const configText = '# 非平衡结论\ngame: betrayRace.yaml\nsim: economy\nfrom: subsystems.economy\n'
    mocks.api.remixGame.mockResolvedValue({
      text: draftText,
      matched: [{ key: 'hidden-roles', name: '隐藏身份', via: ['背叛'] }],
      templateName: 'hidden-info',
      templateLabel: '有限信息/推理',
      configText,
      warnings: [],
    })
    mocks.api.runSim.mockResolvedValue({
      result: { totalVp: 3 }, md: '# economy 模拟报告\n', json: '{}', seed: 42, runs: 10000,
    })
    const w = mountDesign()
    await flushPromises()
    await w.find('.input-row input').setValue('背叛')
    await buttonByText(w, '生成草案')!.trigger('click')
    await flushPromises()
    await buttonByText(w, '去模拟')!.trigger('click')
    await flushPromises()

    // 自动切到工作台，且两个编辑器拿到草案与配置（无需手动复制粘贴）
    expect(w.findAll('.el-tabs__item').find(t => t.text().includes('模拟工作台'))!.classes()).toContain('is-active')
    const areas = w.findAll('textarea')
    expect(areas[0].element.value).toBe(draftText)
    expect(areas[1].element.value).toBe(configText)
    expect(w.text()).toContain('来自「关键词重组」的草案')
    expect(w.text()).toContain('有限信息/推理 · hidden-info')
    expect(w.text()).toContain('非平衡结论')

    await buttonByText(w, '运行模拟')!.trigger('click')
    await flushPromises()
    expect(mocks.api.runSim).toHaveBeenCalledWith({ gameText: draftText, configText })

    // 用户改动草案后来源提示消失，避免把编辑后的文档误标为模板草案
    await w.findAll('textarea')[0].setValue('manual edit')
    expect(w.text()).not.toContain('来自「关键词重组」的草案')
  })

  it('选 diceThrone 预置填充两 textarea；xiangqi 预置显示演示警示', async () => {
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    const select = w.find('.preset-select').findComponent(ElSelect)
    await select.emit('update:modelValue', 'diceThrone')
    await flushPromises()
    const areas = w.findAll('textarea')
    expect(areas[0].element.value).toContain('diceThrone')
    expect(areas[1].element.value).toContain('conflict')
    expect(w.text()).not.toContain('不构成样本平衡证据')
    await select.emit('update:modelValue', 'xiangqi')
    await flushPromises()
    expect(w.text()).toContain('演示数据，非样本数值——不构成样本平衡证据')
    expect(w.findAll('textarea')[1].element.value).toContain('演示数据，非样本数值')
  })

  it('运行模拟：端点收到双文本，标量表格 + md pre，下载 md 为 Blob', async () => {
    mocks.api.runSim.mockResolvedValue({
      result: { probability: 0.5, note: 'ok' },
      md: '# dice 模拟报告\n\n## 结果\n',
      json: '{"result":{}}',
      seed: 42,
      runs: 100,
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    const areas = w.findAll('textarea')
    await areas[0].setValue('G')
    await areas[1].setValue('C')
    await buttonByText(w, '运行模拟')!.trigger('click')
    await flushPromises()
    expect(mocks.api.runSim).toHaveBeenCalledWith({ gameText: 'G', configText: 'C' })
    expect(w.find('.result-table').text()).toContain('probability')
    expect(w.find('.result-table').text()).toContain('0.5')
    expect(w.find('.report-md').text()).toContain('# dice 模拟报告')
    await buttonByText(w, '下载 md')!.trigger('click')
    expect(createObjectURL).toHaveBeenCalledTimes(1)
    const blob = createObjectURL.mock.calls[0][0] as Blob
    expect(await blobText(blob)).toContain('# dice 模拟报告')
  })

  it('校验文档：失败列出错误，成功显示通过', async () => {
    mocks.api.validateGame.mockResolvedValue({ ok: false, errors: ['未知机制 key: x'] })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    await w.findAll('textarea')[0].setValue('bad')
    await buttonByText(w, '校验文档')!.trigger('click')
    await flushPromises()
    expect(mocks.api.validateGame).toHaveBeenCalledWith('bad')
    expect(w.text()).toContain('未知机制 key: x')
    mocks.api.validateGame.mockResolvedValue({ ok: true, errors: [] })
    await buttonByText(w, '校验文档')!.trigger('click')
    await flushPromises()
    expect(w.text()).toContain('校验通过')
  })

  it('参数扫描：runSweep 被调，md 渲染，json 下载可用', async () => {
    mocks.api.runSweep.mockResolvedValue({
      rows: [
        { value: 3, result: { vp: 1 } },
        { value: 5, result: { vp: 2 } },
      ],
      md: '# 参数扫描报告\n',
      json: '{"rows":[]}',
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    const areas = w.findAll('textarea')
    await areas[0].setValue('G')
    await areas[1].setValue('C')
    await buttonByText(w, '参数扫描')!.trigger('click')
    await flushPromises()
    expect(mocks.api.runSweep).toHaveBeenCalledWith({ gameText: 'G', configText: 'C' })
    expect(w.find('.report-md').text()).toContain('# 参数扫描报告')
    await buttonByText(w, '下载 json')!.trigger('click')
    const blob = createObjectURL.mock.calls[0][0] as Blob
    expect(await blobText(blob)).toBe('{"rows":[]}')
  })

  it('runSim 失败 → ElMessage.error 展示后端消息', async () => {
    const errorSpy = vi.spyOn(ElMessage, 'error').mockImplementation(() => ({}) as any)
    mocks.api.runSim.mockRejectedValue(new Error('runs 超出上限: 60000 > 50000'))
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    await buttonByText(w, '运行模拟')!.trigger('click')
    await flushPromises()
    expect(errorSpy).toHaveBeenCalledWith('runs 超出上限: 60000 > 50000')
    errorSpy.mockRestore()
  })

  // ===== P0 打通断点 =====

  it('P0-1 重组草案一键存草稿：正文进 gameText、同源配置进 configText 信封，免复制', async () => {
    mocks.api.remixGame.mockResolvedValue({
      text: 'schemaVersion: 1\nmeta:\n  key: betrayRace\n',
      matched: [{ key: 'hidden-roles', name: '隐藏身份', via: [] }],
      templateName: 'hidden-info',
      templateLabel: '有限信息/推理',
      configText: '# 同源配置\nsim: economy\n',
      warnings: [],
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '关键词重组')
    await w.find('.input-row input').setValue('背叛 竞速')
    await buttonByText(w, '生成草案')!.trigger('click')
    await flushPromises()
    await buttonByText(w, '存草稿')!.trigger('click')
    await flushPromises()

    expect(mocks.designerApi.saveDraft).toHaveBeenCalledTimes(1)
    const body = mocks.designerApi.saveDraft.mock.calls[0][0]
    expect(body.id).toBeUndefined()
    expect(body.name).toBe('重组草案 · 背叛 竞速') // 无 gameKey 时用关键词命名
    expect(body.gameText).toContain('betrayRace')
    const envelope = JSON.parse(body.configText)
    expect(envelope.kind).toBe('dicego-draft-content')
    expect(envelope.workbench.simConfig).toContain('sim: economy')
    expect(envelope.workbench.sourceLabel).toContain('关键词重组')
  })

  it('P0-2 工作台整页保存：双编辑器 + 来源 + 报告一次落库，第二次保存更新同一草稿', async () => {
    mocks.api.runSim.mockResolvedValue({
      result: { totalVp: 3 }, md: '# 报告\nvp=3', json: '{"result":{}}', seed: 42, runs: 100,
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    const areas = w.findAll('textarea')
    await areas[0].setValue('meta:\n  key: myGame\n')
    await areas[1].setValue('sim: economy\n')
    await buttonByText(w, '运行模拟')!.trigger('click')
    await flushPromises()
    await buttonByText(w, '存为草稿')!.trigger('click')
    await flushPromises()

    expect(mocks.designerApi.saveDraft).toHaveBeenCalledTimes(1)
    const first = mocks.designerApi.saveDraft.mock.calls[0][0]
    expect(first.name).toBe('myGame')
    expect(first.gameText).toContain('myGame')
    const env = JSON.parse(first.configText)
    expect(env.workbench.simConfig).toBe('sim: economy\n')
    expect(env.workbench.run.md).toBe('# 报告\nvp=3')
    expect(env.workbench.run.savedAt).toBeTruthy()
    // 已绑定草稿 → 按钮变「整页保存」，再次保存带 id 更新
    expect(buttonByText(w, '整页保存')).toBeDefined()
    await buttonByText(w, '整页保存')!.trigger('click')
    await flushPromises()
    expect(mocks.designerApi.saveDraft).toHaveBeenCalledTimes(2)
    expect(mocks.designerApi.saveDraft.mock.calls[1][0].id).toBe(7)
  })

  it('P0-3 报告回流草稿：运行后点回流，当前报告随整页一起存草稿', async () => {
    mocks.api.runSweep.mockResolvedValue({
      rows: [{ value: 3, result: { vp: 1 } }], md: '# 扫描报告\n', json: '{}',
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    const areas = w.findAll('textarea')
    await areas[0].setValue('meta:\n  key: sweepGame\n')
    await areas[1].setValue('sim: economy\n')
    await buttonByText(w, '参数扫描')!.trigger('click')
    await flushPromises()
    await buttonByText(w, '报告回流草稿')!.trigger('click')
    await flushPromises()

    expect(mocks.designerApi.saveDraft).toHaveBeenCalledTimes(1)
    const env = JSON.parse(mocks.designerApi.saveDraft.mock.calls[0][0].configText)
    expect(env.workbench.sweep.md).toBe('# 扫描报告\n')
    expect(env.workbench.sweep.rows).toHaveLength(1)
  })

  it('P0-4 草稿整页载入工作台：从我的草稿点「工作台打开」还原正文/配置/报告', async () => {
    mocks.designerApi.listDrafts.mockResolvedValue([{ id: 42, name: '续玩草稿', updateTime: null }])
    mocks.designerApi.getDraft.mockResolvedValue({
      id: 42,
      userId: 1,
      name: '续玩草稿',
      gameText: 'meta:\n  key: resumeGame\n',
      configText: JSON.stringify({
        kind: 'dicego-draft-content', version: 1,
        board: [],
        workbench: {
          simConfig: 'sim: dice\n', sourceLabel: '预置：王权骰铸',
          run: { result: {}, md: '# 旧报告\n', json: '{}', seed: 42, runs: 100, savedAt: 'x' },
        },
      }),
      createTime: null,
      updateTime: null,
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '我的草稿')
    const open = w.findAll('button').find((b) => b.text().trim() === '工作台打开')
    expect(open).toBeDefined()
    await open!.trigger('click')
    await flushPromises()

    expect(w.findAll('.el-tabs__item').find((t) => t.text().includes('模拟工作台'))!.classes()).toContain('is-active')
    const areas = w.findAll('textarea')
    expect(areas[0].element.value).toContain('resumeGame')
    expect(areas[1].element.value).toContain('sim: dice')
    expect(w.text()).toContain('已从草稿「续玩草稿」载入')
    expect(w.find('.report-md').text()).toContain('# 旧报告')
    // 载入后续存应更新同一草稿
    await buttonByText(w, '整页保存')!.trigger('click')
    await flushPromises()
    expect(mocks.designerApi.saveDraft.mock.calls[0][0].id).toBe(42)
  })

  // ===== P1 知识库检索 =====

  it('P1-1 机制体验词检索：体验词命中机制、命中词高亮、空格叠加收窄', async () => {
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '机制库')
    // 体验词命中：派工人命中 worker-placement，而非靠名称
    await w.find('.mech-search input').setValue('派工人')
    expect(w.findAll('.mech-item')).toHaveLength(1)
    expect(w.find('.mech-item').text()).toContain('工人放置')
    expect(w.find('.exp-tag.hit').text()).toBe('派工人') // 命中的那条体验词高亮
    // 空格叠加：两个体验词须同时命中同一机制才留下
    await w.find('.mech-search input').setValue('派工人 抽牌')
    expect(w.findAll('.mech-item')).toHaveLength(0)
    await w.find('.mech-search input').setValue('派工人 抢位')
    expect(w.findAll('.mech-item')).toHaveLength(1)
  })

  it('P1-2 样本按分区筛选：选项从样本派生，切换后仅显示目标分区卡片', async () => {
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '样本库')
    expect(w.text()).toContain('7 / 7 款')
    const selects = w.findAll('.sample-filters .el-select')
    expect(selects.length).toBeGreaterThanOrEqual(2)
    // zone 选择器选中 narrative → 只剩 avalon + diceThrone 两张（样本 mock 里 zone=narrative）
    await selects[0].findComponent(ElSelect).emit('update:modelValue', 'narrative')
    await flushPromises()
    expect(w.findAll('.sample-card')).toHaveLength(2)
    expect(w.text()).toContain('2 / 7 款')
    // 清除筛选恢复
    const clear = w.findAll('button').find((b) => b.text().trim() === '清除筛选')!
    await clear.trigger('click')
    await flushPromises()
    expect(w.findAll('.sample-card')).toHaveLength(7)
  })

  it('P1-3 样本按机制筛选：机制中文名来自机制库，选中后只看含该机制的样本', async () => {
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '样本库')
    // sampleEntries() 里所有样本 mechanisms=['engine-building']；机制库给它中文名
    const mechSelect = w.findAll('.sample-filters .el-select')[1].findComponent(ElSelect)
    await mechSelect.emit('update:modelValue', 'engine-building')
    await flushPromises()
    expect(w.findAll('.sample-card')).toHaveLength(7)
    expect(w.find('.sample-card .tag.active').exists()).toBe(true)
  })

  it('P2-1 模拟结果图表化 + 红旗提示直接出现在工作台', async () => {
    mocks.api.runSim.mockResolvedValue({
      result: { exact: { pmf: [0.25, 0.5, 0.25], probability: 0.5 } },
      md: '# dice 模拟报告\n', json: '{}', seed: 42, runs: 100,
      flags: [{ level: 'red', title: '阵营胜率失衡', detail: '攻方 80%', rubric: '3. 先手优势' }],
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    await w.findAll('textarea')[0].setValue('G')
    await buttonByText(w, '运行模拟')!.trigger('click')
    await flushPromises()
    expect(w.findAll('.chart-card').length).toBeGreaterThan(0)
    expect(w.text()).toContain('命中骰数的精确分布')
    expect(w.find('.flag-list').text()).toContain('阵营胜率失衡')
    expect(w.find('.flag.red').exists()).toBe(true)
    expect(w.find('.flag').text()).toContain('3. 先手优势')
  })

  it('P2-2 多方案对比：快照入表并随整页保存落库', async () => {
    mocks.api.runSim.mockResolvedValue({
      result: { probability: 0.5, note: '方案甲' },
      md: '# A\n', json: '{}', seed: 42, runs: 100, flags: [],
    })
    const w = mountDesign()
    await flushPromises()
    await switchTab(w, '模拟工作台')
    await w.findAll('textarea')[0].setValue('G')
    await buttonByText(w, '运行模拟')!.trigger('click')
    await flushPromises()
    await w.find('.compare-bar input').setValue('方案甲')
    await buttonByText(w, '加入对比')!.trigger('click')
    await flushPromises()
    expect(w.text()).toContain('多方案对比（1）')
    expect(w.text()).toContain('方案甲')
    expect(w.find('.compare-table').text()).toContain('probability')
    await buttonByText(w, '存为草稿')!.trigger('click')
    await flushPromises()
    const body = mocks.designerApi.saveDraft.mock.calls[0][0]
    expect(body.configText).toContain('"comparison"')
    expect(body.configText).toContain('方案甲')
  })
})
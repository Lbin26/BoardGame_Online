import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'

import DesignChatPanel from '@/views/design/DesignChatPanel.vue'

const mocks = vi.hoisted(() => ({
  remixGame: vi.fn(),
  runSim: vi.fn(),
  runSweep: vi.fn(),
  saveDraft: vi.fn(),
}))

vi.mock('@/api/design', () => ({
  remixGame: mocks.remixGame,
  runSim: mocks.runSim,
  runSweep: mocks.runSweep,
}))
vi.mock('@/api/designer', () => ({ saveDraft: mocks.saveDraft }))

enableAutoUnmount(afterEach)

const MECHS = [
  { key: 'worker-placement', name: '工人放置', nameEn: 'Worker Placement', zone: '行动结构', elements: {}, experiences: ['派工人'], aliases: [] },
  { key: 'engine-building', name: '引擎构建', nameEn: 'Engine Building', zone: '卡牌', elements: {}, experiences: ['滚雪球'], aliases: [] },
]

const SAMPLES = [
  { key: 'splendor', text: '', doc: {
    meta: { key: 'splendor', name: '璀璨宝石', zone: 'card' },
    mechanisms: ['worker-placement'],
    analysis: { confidence: 'medium', whyFun: '谈判', remixable: ['行动位竞争'], pitfalls: '', sources: [] },
  } },
]

function remixResp() {
  return {
    text: 'schemaVersion: 1\nmeta:\n  key: silkRoad\n',
    matched: [{ key: 'worker-placement', name: '工人放置', via: ['派工人'] }],
    templateName: 'engine', templateLabel: '引擎模板',
    configText: 'game: silkRoad.yaml\nsim: economy\nfrom: subsystems.economy\nseed: 42\nruns: 1000\n',
    warnings: [],
  }
}

function runResp(flags: any[] = []) {
  return { result: { noSink: false }, md: '# economy 报告', json: '{}', seed: 42, runs: 1000, flags }
}

function mountPanel() {
  return mount(DesignChatPanel, {
    props: { samples: SAMPLES as any, mechanisms: MECHS as any },
    global: { plugins: [ElementPlus] },
  })
}

function btn(w: ReturnType<typeof mountPanel>, text: string) {
  return w.findAll('button').find(b => b.text().trim() === text)
}

async function send(w: ReturnType<typeof mountPanel>, text: string) {
  await w.find('.composer-input').setValue(text)
  await btn(w, '发送')!.trigger('click')
  await flushPromises()
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.remixGame.mockResolvedValue(remixResp())
  mocks.runSim.mockResolvedValue(runResp())
  mocks.runSweep.mockResolvedValue({ rows: [{ value: 3, result: {} }], md: '# 扫描', json: '{}', flags: [] })
  mocks.saveDraft.mockResolvedValue(42)
  vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:mock'), revokeObjectURL: vi.fn() }))
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
})
afterEach(() => vi.unstubAllGlobals())

describe('对话设计面板（P3）', () => {
  it('渲染 7 阶段进度条与 4 个确认门标记', () => {
    const w = mountPanel()
    expect(w.findAll('.stage-node')).toHaveLength(7)
    expect(w.findAll('.gate-mark')).toHaveLength(4)
    expect(w.find('.stage-now').text()).toContain('①明确意图')
  })

  it('①带点子：解析意图 → 确认门 → ②自动起草游戏文档', async () => {
    const w = mountPanel()
    await send(w, '做一个丝绸之路贸易的 2-4 人游戏，45 分钟，派工人抢行动位，核心体验是讨价还价')
    expect(w.text()).toContain('丝绸之路贸易')
    expect(w.find('.confirm-bar').exists()).toBe(true)
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises()
    expect(mocks.remixGame).toHaveBeenCalled()
    expect(w.find('.stage-now').text()).toContain('②起草规则')
    // applyDraft 后再次进入确认门
    expect(w.find('.confirm-bar').exists()).toBe(true)
    expect(w.find('.artifact-body').text()).toContain('schemaVersion')
  })

  it('①模糊方向：走求创意入口，点选创意后再确认', async () => {
    const w = mountPanel()
    await send(w, '想要个轻策游戏')
    expect(w.findAll('.idea-card').length).toBeGreaterThan(0)
    expect(w.find('.confirm-bar').exists()).toBe(false)
    await w.find('.idea-card').trigger('click')
    await flushPromises()
    expect(w.find('.confirm-bar').exists()).toBe(true)
    expect(w.text()).toContain('确认意图')
  })

  it('全流程：确认门推进到数值验证，跑模拟后进入评审', async () => {
    const w = mountPanel()
    await send(w, '做一个派工人的 2-4 人游戏，45 分钟，核心体验是讨价还价')
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises() // → ② draft 自动起草，停在确认门
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises() // → ③ compare 自动，进 ④ validate
    expect(w.find('.stage-now').text()).toContain('④数值验证')
    expect(w.find('.sim-controls').exists()).toBe(true)
    await btn(w, '跑配置模拟')!.trigger('click')
    await flushPromises()
    expect(mocks.runSim).toHaveBeenCalled()
    expect(w.text()).toContain('已跑 1 组')
    // 有证据后开确认门进 ⑤
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises()
    // ⑤评审自动产出 9 条并进 ⑥迭代；评审消息与状态应存在
    expect(w.text()).toContain('评审')
    expect(w.find('.stage-now').text()).toContain('⑥迭代')
  })

  it('确认门改判：记录意见、解锁当前阶段', async () => {
    const w = mountPanel()
    await send(w, '做一个派工人的 2-4 人游戏，45 分钟，核心体验是讨价还价')
    expect(w.find('.confirm-bar').exists()).toBe(true)
    await btn(w, '改一下')!.trigger('click')
    await flushPromises()
    expect(w.find('.confirm-bar').exists()).toBe(false)
    expect(w.text()).toContain('改判')
  })

  it('模拟失败 → 系统消息提示，不崩页面', async () => {
    mocks.runSim.mockRejectedValue(new Error('runs 超出上限'))
    const w = mountPanel()
    await send(w, '做一个派工人的 2-4 人游戏，45 分钟，核心体验是讨价还价')
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises()
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises()
    await btn(w, '跑配置模拟')!.trigger('click')
    await flushPromises()
    expect(w.text()).toContain('模拟失败')
    expect(w.find('.stage-now').text()).toContain('④数值验证')
  })

  it('草稿接力：保存会话到草稿信封并发出事件', async () => {
    const w = mountPanel()
    await send(w, '做一个派工人的 2-4 人游戏，45 分钟，核心体验是讨价还价')
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises()
    // 直接在起草阶段存草稿（不必走完全流程）
    await w.find('.name-input').setValue('丝路设计')
    await btn(w, '存草稿')!.trigger('click')
    await flushPromises()
    expect(mocks.saveDraft).toHaveBeenCalled()
    const body = mocks.saveDraft.mock.calls[0][0]
    expect(body.name).toBe('丝路设计')
    expect(body.configText).toContain('"conversation"')
    expect(w.emitted('draft-saved')).toBeTruthy()
  })

  it('载入草稿会话 → 续聊恢复阶段与消息', async () => {
    const w = mount(DesignChatPanel, {
      props: {
        samples: SAMPLES as any, mechanisms: MECHS as any,
        loadedFlow: {
          version: 1, sessionId: 'restored', stage: 'validate', pendingConfirm: false,
          messages: [{ id: 'm1', role: 'assistant', kind: 'text', text: '续聊消息', at: 'ts' }],
          intent: null, ideas: [], selectedIdeaId: null, gameText: '', rulesText: '', configText: '',
          draft: null, borrowed: [], sims: [], review: [], journal: [], exports: null, decisions: [],
          startedAt: 'ts', updatedAt: 'ts',
        },
      },
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()
    expect(w.find('.stage-now').text()).toContain('④数值验证')
    expect(w.text()).toContain('续聊消息')
  })

  it('送入工作台：发出带游戏文本与配置的状态', async () => {
    const w = mountPanel()
    await send(w, '做一个派工人的 2-4 人游戏，45 分钟，核心体验是讨价还价')
    await btn(w, '确认继续')!.trigger('click')
    await flushPromises()
    await btn(w, '送入模拟工作台 →')!.trigger('click')
    const emitted = w.emitted('send-to-workbench') as any[]
    expect(emitted).toBeTruthy()
    expect(emitted[0][0].gameText).toContain('schemaVersion')
    expect(emitted[0][0].simConfig).toContain('sim: economy')
  })
})

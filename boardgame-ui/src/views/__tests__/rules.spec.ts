import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'

import Rules from '@/views/rules/index.vue'

const mocks = vi.hoisted(() => ({
  push: vi.fn(),
  back: vi.fn(),
  gameKey: 'splendor',
}))

vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { gameKey: mocks.gameKey } }),
  useRouter: () => ({ push: mocks.push, back: mocks.back }),
}))

function mountRules(key = 'splendor') {
  mocks.gameKey = key
  return mount(Rules)
}

describe('rules page', () => {
  it('只显示「返回」按钮，不出现「返回大厅」', async () => {
    const w = mountRules('splendor')
    await flushPromises()
    const texts = w.findAll('button').map((b) => b.text().trim())
    expect(texts).toContain('⬅ 返回')
    expect(texts.join(' ')).not.toContain('返回大厅')
  })

  it('渲染规则书章节与目录', async () => {
    const w = mountRules('splendor')
    await flushPromises()
    expect(w.text()).toContain('璀璨宝石 Splendor')
    expect(w.text()).toContain('游戏目标')
    expect(w.findAll('.rule-section').length).toBeGreaterThanOrEqual(3)
  })

  it('胡闹运动会规则页追加选手图鉴，展示全部角色技能', async () => {
    const w = mountRules('magicalAthlete')
    await flushPromises()
    expect(w.text()).toContain('选手图鉴')
    expect(w.find('#catalog').exists()).toBe(true)
    expect(w.findAll('#catalog .catalog-card').length).toBe(36)
    expect(w.find('#catalog').text()).toContain('主骰1/2可把移动基数替换为4')
  })

  it('王权骰铸规则页追加英雄图鉴，展示骰面/技能/指示物', async () => {
    const w = mountRules('diceThrone')
    await flushPromises()
    expect(w.find('#catalog').exists()).toBe(true)
    expect(w.find('#catalog').text()).toContain('英雄图鉴')
    expect(w.findAll('#catalog .codex-hero-card').length).toBe(2)
    expect(w.find('#catalog').text()).toContain('火法')
    expect(w.find('#catalog').text()).toContain('铁卫')
    expect(w.find('#catalog').text()).toContain('火焰×3+')
    expect(w.find('#catalog').text()).toContain('火焰专精')
    expect(w.findAll('#catalog .codex-die').length).toBe(8)
  })

  it('茂林源记规则页合并原板块内容：派系日程与图鉴', async () => {
    const w = mountRules('root')
    await flushPromises()
    expect(w.find('#schedule').exists()).toBe(true)
    expect(w.find('#schedule').text()).toContain('黎明')
    expect(w.find('#schedule').text()).toContain('白天')
    expect(w.find('#schedule').text()).toContain('夜晚')
    expect(w.find('#catalog').text()).toContain('图鉴')
    expect(w.find('#catalog .root-board-page').exists()).toBe(true)
    expect(w.text()).not.toContain('进入板块')
  })

  it('未知游戏显示兜底且按钮同为「返回」', async () => {
    const w = mountRules('unknown')
    await flushPromises()
    expect(w.text()).toContain('暂无')
    expect(w.findAll('button').map((b) => b.text().trim())).toEqual(['⬅ 返回', '返回'])
  })
})

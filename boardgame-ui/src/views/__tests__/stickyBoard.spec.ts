import { afterEach, describe, expect, it } from 'vitest'
import { defineComponent, ref } from 'vue'
import { enableAutoUnmount, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'

import StickyBoard from '@/views/design/StickyBoard.vue'
import { parseBoard, serializeBoard, type StickyNote } from '@/views/design/stickyBoard'

enableAutoUnmount(afterEach)

const makeHost = (initial: StickyNote[] = []) =>
  defineComponent({
    components: { StickyBoard },
    setup() {
      const notes = ref<StickyNote[]>(initial)
      return { notes }
    },
    template: '<StickyBoard v-model="notes" />',
  })

describe('stickyBoard 序列化', () => {
  it('往返保留便签数据（含形状）', () => {
    const notes: StickyNote[] = [
      { id: 'a', text: '组件：卡牌', color: 'blue', shape: 'square', x: 12, y: 34 },
      { id: 'b', text: '胜利条件', color: 'green', shape: 'circle', x: 200, y: 40 },
    ]
    expect(parseBoard(serializeBoard(notes))).toEqual(notes)
  })

  it('空文本得到空画板', () => {
    expect(parseBoard(null)).toEqual([])
    expect(parseBoard('')).toEqual([])
  })

  it('旧版纯文本兜底成一张便签，不丢内容', () => {
    const legacy = '# 模拟配置\nsim: economy'
    expect(parseBoard(legacy)).toEqual([
      { id: 'legacy-text', text: legacy, color: 'yellow', shape: 'sticky', x: 24, y: 24 },
    ])
  })

  it('v1 数据无 shape 字段时按便签纸兼容', () => {
    const v1 = JSON.stringify({
      kind: 'dicego-sticky-board',
      version: 1,
      notes: [{ id: 'x', text: 't', color: 'pink', x: 10, y: 20 }],
    })
    expect(parseBoard(v1)).toEqual([
      { id: 'x', text: 't', color: 'pink', shape: 'sticky', x: 10, y: 20 },
    ])
  })

  it('非法颜色/形状/坐标被归一化', () => {
    const raw = JSON.stringify({
      kind: 'dicego-sticky-board',
      version: 2,
      notes: [{ id: 'x', text: 't', color: 'rainbow', shape: 'triangle', x: 'bad', y: -5 }],
    })
    expect(parseBoard(raw)).toEqual([
      { id: 'x', text: 't', color: 'yellow', shape: 'sticky', x: 24, y: -5 },
    ])
  })
})

describe('StickyBoard 便签墙', () => {
  const mountBoard = (initial: StickyNote[] = []) =>
    mount(makeHost(initial), { global: { plugins: [ElementPlus] } })

  it('新增便签后可编辑文字、换色、删除', async () => {
    const wrapper = mountBoard()
    const add = wrapper.findAll('button').find((b) => b.text().includes('新便签'))!
    await add.trigger('click')
    expect(wrapper.findAll('.sticky-note')).toHaveLength(1)

    const textarea = wrapper.find<HTMLTextAreaElement>('.note-text')
    await textarea.setValue('资源系统')
    expect(wrapper.find<HTMLTextAreaElement>('.note-text').element.value).toBe('资源系统')

    const dots = wrapper.findAll('.note-colors .color-dot')
    expect(dots).toHaveLength(5)
    await dots[2].trigger('click') // 天空蓝
    expect(wrapper.find('.sticky-note').classes()).toContain('tone-blue')

    await wrapper.find('.note-del').trigger('click')
    expect(wrapper.findAll('.sticky-note')).toHaveLength(0)
  })

  it('形状按钮循环切换四种形状', async () => {
    const wrapper = mountBoard()
    await wrapper.findAll('button').find((b) => b.text().includes('新便签'))!.trigger('click')
    const shapeBtn = wrapper.find('.shape-btn')
    expect(wrapper.find('.sticky-note').classes()).toContain('shape-sticky')
    await shapeBtn.trigger('click') // → square
    expect(wrapper.find('.sticky-note').classes()).toContain('shape-square')
    await shapeBtn.trigger('click') // → circle
    expect(wrapper.find('.sticky-note').classes()).toContain('shape-circle')
    await shapeBtn.trigger('click') // → round
    expect(wrapper.find('.sticky-note').classes()).toContain('shape-round')
    await shapeBtn.trigger('click') // → sticky 回到循环起点
    expect(wrapper.find('.sticky-note').classes()).toContain('shape-sticky')
  })

  it('按默认形状选择新建便签', async () => {
    const wrapper = mountBoard()
    const select = wrapper.find<HTMLSelectElement>('.shape-picker select')
    await select.setValue('circle')
    await wrapper.findAll('button').find((b) => b.text().includes('新便签'))!.trigger('click')
    expect(wrapper.find('.sticky-note').classes()).toContain('shape-circle')
  })

  it('清空按钮移除全部便签', async () => {
    const wrapper = mountBoard()
    const add = wrapper.findAll('button').find((b) => b.text().includes('新便签'))!
    await add.trigger('click')
    await add.trigger('click')
    expect(wrapper.findAll('.sticky-note')).toHaveLength(2)

    const clear = wrapper.findAll('button').find((b) => b.text().trim() === '清空')!
    await clear.trigger('click')
    expect(wrapper.findAll('.sticky-note')).toHaveLength(0)
  })

  it('空画板显示引导文案', () => {
    const wrapper = mountBoard()
    expect(wrapper.find('.board-empty').text()).toContain('空白画板')
  })
})

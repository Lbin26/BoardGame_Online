import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'

import MessageCenter from '@/components/MessageCenter.vue'
import type { FeedbackVo } from '@/api/feedback'

const mocks = vi.hoisted(() => ({
  readAllNotices: vi.fn(),
  refreshNotices: vi.fn(),
  listAllFeedback: vi.fn(),
  listMyFeedback: vi.fn(),
  handleFeedback: vi.fn(),
  handleAllFeedback: vi.fn(),
}))

vi.mock('@/store/user', () => ({
  useUserStore: () => ({
    userInfo: { userName: 'admin', nickName: '管理员' },
    roleGroup: '超级管理员',
  }),
}))

vi.mock('@/api/feedback', () => ({
  listAllFeedback: mocks.listAllFeedback,
  listMyFeedback: mocks.listMyFeedback,
  handleFeedback: mocks.handleFeedback,
  handleAllFeedback: mocks.handleAllFeedback,
}))

vi.mock('@/composables/useSystemNotices', async () => {
  const { ref } = await import('vue')
  return {
    useSystemNotices: () => ({
      notices: ref([]),
      unread: ref(0),
      refresh: mocks.refreshNotices,
      openNotice: vi.fn(),
      readAll: mocks.readAllNotices,
      publish: vi.fn(),
    }),
  }
})

enableAutoUnmount(afterEach)

function mountCenter() {
  return mount(MessageCenter, {
    global: { directives: { loading: {} } },
  })
}

function feedback(status: 0 | 1): FeedbackVo {
  return {
    id: 1,
    userId: 2,
    userName: 'alice',
    nickName: '小爱',
    content: '希望增加新游戏',
    status,
    createTime: '2026-12-14T12:00:00',
    updateTime: status === 1 ? '2026-12-14T13:00:00' : null,
  }
}

async function clickByText(wrapper: ReturnType<typeof mountCenter>, text: string): Promise<void> {
  const button = wrapper.findAll('button').find((b) => b.text().includes(text))
  expect(button, `button containing "${text}"`).toBeDefined()
  await button!.trigger('click')
  await flushPromises()
}

describe('MessageCenter 意见反馈（后端数据源）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
    mocks.listAllFeedback.mockResolvedValue([])
    mocks.listMyFeedback.mockResolvedValue([])
    mocks.handleFeedback.mockResolvedValue(undefined)
    mocks.handleAllFeedback.mockResolvedValue(undefined)
  })

  it('管理员有一条未处理意见时显示红点；一键处理后红点消失', async () => {
    let handled = false
    mocks.handleAllFeedback.mockImplementation(async () => {
      handled = true
    })
    mocks.listAllFeedback.mockImplementation(async () => [feedback(handled ? 1 : 0)])

    const wrapper = mountCenter()
    await flushPromises()
    expect(wrapper.find('.mail-badge').text()).toBe('1')

    await wrapper.find('.mail-trigger').trigger('click')
    await clickByText(wrapper, '全部标为已读')
    expect(wrapper.find('.mail-badge').exists()).toBe(false)
    expect(mocks.handleAllFeedback).toHaveBeenCalled()
    expect(mocks.readAllNotices).toHaveBeenCalled()
  })

  it('在意见管理中点击单条意见后红点同步消失', async () => {
    mocks.listAllFeedback.mockResolvedValue([feedback(0)])
    const wrapper = mountCenter()
    await flushPromises()
    expect(wrapper.find('.mail-badge').text()).toBe('1')

    await wrapper.find('.mail-trigger').trigger('click')
    await clickByText(wrapper, '意见管理')
    await wrapper.find('.mail-item').trigger('click')
    await flushPromises()
    expect(mocks.handleFeedback).toHaveBeenCalledWith(1)
    expect(wrapper.find('.mail-badge').exists()).toBe(false)
  })

  it('我的反馈 tab 展示后端返回的本人意见', async () => {
    mocks.listMyFeedback.mockResolvedValue([
      { ...feedback(0), content: '这是我提交的意见', createTime: '2026-12-14T12:34:00' },
    ])
    const wrapper = mountCenter()
    await flushPromises()
    await wrapper.find('.mail-trigger').trigger('click')
    await clickByText(wrapper, '我的反馈')

    expect(mocks.listMyFeedback).toHaveBeenCalled()
    expect(wrapper.text()).toContain('这是我提交的意见')
    expect(wrapper.text()).toContain('待查看')
  })
})

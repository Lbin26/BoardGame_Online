import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'

import MessageCenter from '@/components/MessageCenter.vue'
import { sendOpinion } from '@/api/inbox'

const mocks = vi.hoisted(() => ({
  readAllNotices: vi.fn(),
  refreshNotices: vi.fn(),
}))

vi.mock('@/store/user', () => ({
  useUserStore: () => ({
    userInfo: { userName: 'admin', nickName: '超管' },
    roleGroup: '超级管理员',
  }),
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
  return mount(MessageCenter)
}

async function clickByText(wrapper: ReturnType<typeof mountCenter>, text: string): Promise<void> {
  const button = wrapper.findAll('button').find((b) => b.text().includes(text))
  expect(button, `button containing "${text}"`).toBeDefined()
  await button!.trigger('click')
  await flushPromises()
}

describe('MessageCenter unread badge', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
  })

  it('管理员有一条未处理意见时显示红点，全部标为已读后清空', async () => {
    sendOpinion('alice', '小爱', '希望增加新游戏')
    const wrapper = mountCenter()
    await flushPromises()
    expect(wrapper.find('.mail-badge').text()).toBe('1')

    await wrapper.find('.mail-trigger').trigger('click')
    await clickByText(wrapper, '全部标为已读')
    expect(wrapper.find('.mail-badge').exists()).toBe(false)
    expect(mocks.readAllNotices).toHaveBeenCalled()
  })

  it('在意见管理中点击单条意见后红点同步消失', async () => {
    sendOpinion('bob', '小王', '地图有问题')
    const wrapper = mountCenter()
    await flushPromises()
    expect(wrapper.find('.mail-badge').text()).toBe('1')

    await wrapper.find('.mail-trigger').trigger('click')
    await clickByText(wrapper, '意见管理')
    await wrapper.find('.mail-item').trigger('click')
    await flushPromises()
    expect(wrapper.find('.mail-badge').exists()).toBe(false)
  })
})

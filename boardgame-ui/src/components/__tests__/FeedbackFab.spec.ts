import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'

import FeedbackFab from '@/components/FeedbackFab.vue'

const mocks = vi.hoisted(() => ({
  submitFeedback: vi.fn(),
  listMyFeedback: vi.fn(),
}))

vi.mock('@/api/feedback', () => ({
  submitFeedback: mocks.submitFeedback,
  listMyFeedback: mocks.listMyFeedback,
}))

vi.mock('@/store/user', () => ({
  useUserStore: () => ({
    userInfo: { userName: 'alice', nickName: '小爱' },
  }),
}))

vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
  }
})

enableAutoUnmount(afterEach)

function mountFab() {
  return mount(FeedbackFab, {
    global: { directives: { loading: {} } },
  })
}

describe('FeedbackFab 意见提交与我的反馈', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.submitFeedback.mockResolvedValue(undefined)
    mocks.listMyFeedback.mockResolvedValue([])
  })

  it('提交后切到「我的反馈」并展示刚提交的意见', async () => {
    mocks.listMyFeedback.mockResolvedValue([
      {
        id: 9,
        userId: 2,
        userName: 'alice',
        nickName: '小爱',
        content: '希望增加新桌游',
        status: 0,
        createTime: '2026-12-14T12:34:00',
        updateTime: null,
      },
    ])

    const wrapper = mountFab()
    await wrapper.find('.feedback-trigger').trigger('click')
    await wrapper.find('textarea').setValue('希望增加新桌游')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(mocks.submitFeedback).toHaveBeenCalledWith('希望增加新桌游')
    expect(wrapper.text()).toContain('希望增加新桌游')
    expect(wrapper.text()).toContain('待查看')
  })

  it('空内容不提交', async () => {
    const wrapper = mountFab()
    await wrapper.find('.feedback-trigger').trigger('click')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(mocks.submitFeedback).not.toHaveBeenCalled()
  })
})

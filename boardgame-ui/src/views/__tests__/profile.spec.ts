import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'

import Profile from '@/views/profile/index.vue'

const mocks = vi.hoisted(() => ({
  push: vi.fn(),
  store: {
    userInfo: {
      userId: 1,
      userName: 'alice',
      nickName: '小爱',
      gender: '1',
      age: 20,
      favGameTypes: 'card,abstract',
    } as Record<string, unknown> | null,
    fetchProfile: vi.fn(),
  },
  api: { updateProfile: vi.fn(), uploadAvatar: vi.fn() },
  matchApi: { getRecentMatches: vi.fn(), getAllMatches: vi.fn() },
}))

vi.mock('vue-router', () => ({ useRouter: () => ({ push: mocks.push }) }))
vi.mock('@/store/user', () => ({ useUserStore: () => mocks.store }))
vi.mock('@/api/user', () => mocks.api)
vi.mock('@/api/match', () => mocks.matchApi)
// 战绩卡片经 gameAdapters 反查中文名，这里切断它对三个游戏 api 的依赖链
vi.mock('@/api/xiangqi', () => ({}))
vi.mock('@/api/splendor', () => ({}))
vi.mock('@/api/halliGalli', () => ({}))

enableAutoUnmount(afterEach)

function mountProfile() {
  return mount(Profile, {
    global: {
      plugins: [ElementPlus],
      stubs: { 'el-input-number': { template: '<input />' } },
    },
  })
}

describe('profile page', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.store.userInfo = {
      userId: 1,
      userName: 'alice',
      nickName: '小爱',
      gender: '1',
      age: 20,
      favGameTypes: 'card,abstract',
    }
    mocks.api.updateProfile.mockResolvedValue(undefined)
    mocks.api.uploadAvatar.mockResolvedValue({ ossId: 1, url: '/api/avatar/1' })
    mocks.store.fetchProfile.mockResolvedValue(undefined)
    mocks.matchApi.getRecentMatches.mockResolvedValue({ success: true, matches: [] })
    mocks.matchApi.getAllMatches.mockResolvedValue({ success: true, total: 0, matches: [] })
  })

  it('hydrates form from store and splits favorite zone keys', async () => {
    const w = mountProfile()
    await flushPromises()
    expect((w.find('input[placeholder="请输入昵称"]').element as HTMLInputElement).value).toBe('小爱')
    expect((w.find('input:disabled').element as HTMLInputElement).value).toBe('alice')
    expect(w.text()).toContain('卡牌构筑')
    const checked = w.findAll('input[type="checkbox"]')
      .filter((cb) => (cb.element as HTMLInputElement).checked)
      .map((cb) => (cb.element as HTMLInputElement).value)
    expect(checked).toEqual(['card', 'abstract'])
  })

  it('submits joined zone keys and refreshes store without navigating', async () => {
    const w = mountProfile()
    await flushPromises()
    await w.find('input[placeholder="请输入昵称"]').setValue('新昵称')

    await w.find('.profile-actions button').trigger('click')
    await flushPromises()

    expect(mocks.api.updateProfile).toHaveBeenCalledWith({
      nickName: '新昵称',
      gender: '1',
      age: 20,
      favGameTypes: 'card,abstract',
    })
    expect(mocks.store.fetchProfile).toHaveBeenCalledOnce()
    expect(mocks.push).not.toHaveBeenCalled()
  })

  it('does not submit when nickName is empty', async () => {
    const w = mountProfile()
    await flushPromises()
    await w.find('input[placeholder="请输入昵称"]').setValue('   ')
    await w.find('.profile-actions button').trigger('click')
    await flushPromises()
    expect(mocks.api.updateProfile).not.toHaveBeenCalled()
  })

  it('头像：无 avatarUrl 时显示昵称首字，有则显示图片', async () => {
    const w1 = mountProfile()
    await flushPromises()
    expect(w1.find('.avatar-fallback').exists()).toBe(true)
    expect(w1.find('.avatar-fallback').text()).toBe('小')
    expect(w1.find('.avatar-image').exists()).toBe(false)

    // 有头像地址时改显示图片
    mocks.store.userInfo!.avatarUrl = '/api/avatar/1'
    const w2 = mountProfile()
    await flushPromises()
    expect(w2.find('.avatar-image').exists()).toBe(true)
    expect(w2.find('.avatar-image').attributes('src')).toBe('/api/avatar/1')
    delete mocks.store.userInfo!.avatarUrl
  })

  it('头像：点击头像触发文件选择，选图后上传并刷新资料', async () => {
    const w = mountProfile()
    await flushPromises()
    const clickSpy = vi.spyOn(w.find('.avatar-file-input').element as HTMLInputElement, 'click')
    await w.find('.avatar-button').trigger('click')
    expect(clickSpy).toHaveBeenCalledOnce()

    const file = new File(['x'], 'a.png', { type: 'image/png' })
    const input = w.find('.avatar-file-input')
    Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
    await input.trigger('change')
    await flushPromises()

    expect(mocks.api.uploadAvatar).toHaveBeenCalledWith(file)
    expect(mocks.store.fetchProfile).toHaveBeenCalled()
  })

  it('头像：非图片文件被拒绝，不发起上传', async () => {
    const w = mountProfile()
    await flushPromises()
    const file = new File(['x'], 'a.txt', { type: 'text/plain' })
    const input = w.find('.avatar-file-input')
    Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
    await input.trigger('change')
    await flushPromises()
    expect(mocks.api.uploadAvatar).not.toHaveBeenCalled()
  })

  it('战局记录：分页接口按当前页码请求并渲染明细', async () => {
    mocks.matchApi.getAllMatches.mockResolvedValue({
      success: true,
      total: 1,
      pageNum: 1,
      pageSize: 10,
      matches: [
        {
          matchNo: 'M9',
          gameCode: 'halli_galli',
          playerCount: 3,
          seatNo: 2,
          rankNo: 1,
          score: 42,
          win: true,
          status: '2',
          startTime: '2026-11-21T20:00:00',
          endTime: '2026-11-21T20:12:00',
        },
      ],
    })
    const w = mountProfile()
    await flushPromises()
    expect(mocks.matchApi.getAllMatches).toHaveBeenCalledWith(1, 10)
    expect(w.find('.all-card').text()).toContain('战局记录')
    expect(w.find('.all-card').text()).toContain('德国心脏病 Halli Galli')
    expect(w.find('.all-card').text()).toContain('42')
  })
})

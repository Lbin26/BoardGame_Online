import { describe, it, expect, beforeAll, afterAll } from 'vitest'
import type { AddressInfo } from 'node:net'
import type http from 'node:http'
import { createApp } from '../src/app.js'

let server: http.Server
let base = ''

beforeAll(async () => {
  server = createApp()
  await new Promise<void>(r => server.listen(0, '127.0.0.1', r))
  base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`
})
afterAll(async () => { await new Promise(r => server.close(r)) })

const post = (body: unknown) =>
  fetch(`${base}/design-api/remix`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: typeof body === 'string' ? body : JSON.stringify(body),
  })

describe('POST /design-api/remix（真实 HTTP）', () => {
  it('关键词拼装 → 200，草案通过校验，返回机制/模板/警告', async () => {
    const res = await post({ keywords: ['背叛', '竞速', '有限信息'], key: 'betrayRace' })
    expect(res.status).toBe(200)
    const b = await res.json()
    expect(b.text).toContain('schemaVersion: 1')
    expect(b.matched.map((m: { key: string }) => m.key)).toContain('hidden-roles')
    expect(b.templateName).toBe('hidden-info')
    expect(b.warnings.some((w: string) => w.includes('数值模板'))).toBe(true)
    const check = await fetch(`${base}/design-api/validate`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ text: b.text }),
    })
    expect((await check.json()).ok).toBe(true)
  })

  it('/remix 的草案与配置可直接送 /run 跑出报告（闭环）', async () => {
    const remix = await (await post({ keywords: ['引擎', '构筑'], key: 'engineDraft' })).json()
    expect(remix.configText).toContain('sim: economy')
    expect(remix.configText).toContain('engine')
    const run = await fetch(`${base}/design-api/run`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ gameText: remix.text, configText: remix.configText }),
    })
    expect(run.status).toBe(200)
    const b = await run.json()
    expect(b.md).toContain('# economy 模拟报告')
    expect(b.json).toContain('engineDraft')
  })

  it('不同关键词选不同模板', async () => {
    const a = await (await post({ keywords: ['引擎', '构筑'] })).json()
    expect(a.templateName).toBe('engine')
    const b = await (await post({ keywords: ['押注', '运气'] })).json()
    expect(b.templateName).toBe('luck')
    const c = await (await post({ keywords: ['合作'] })).json()
    expect(c.templateName).toBe('coop')
  })

  it('无命中 → 200 且回退警告', async () => {
    const b = await (await post({ keywords: ['完全无关的说法'] })).json()
    expect(b.warnings.some((w: string) => w.includes('回退'))).toBe(true)
  })

  it('400 矩阵：空/非数组/超量/非字符串/长 key/畸形 JSON', async () => {
    expect((await post({ keywords: [] })).status).toBe(400)
    expect((await post({ keywords: '背叛' })).status).toBe(400)
    expect((await post({ keywords: Array(21).fill('合作') })).status).toBe(400)
    expect((await post({ keywords: [123] })).status).toBe(400)
    expect((await post({ keywords: ['合作'], key: 123 })).status).toBe(400)
    expect((await post('not json')).status).toBe(400)
  })
})

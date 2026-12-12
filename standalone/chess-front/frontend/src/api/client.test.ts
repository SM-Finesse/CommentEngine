import { afterEach, describe, expect, it, vi } from 'vitest'
import { getComment, getStats, parseRetryAfter } from './client'

function mockFetch(impl: () => Promise<Response>) {
  const fn = vi.fn<typeof fetch>(impl)
  vi.stubGlobal('fetch', fn)
  return fn
}

const json = (body: unknown, status = 200, headers: Record<string, string> = {}) =>
  Promise.resolve(new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } }))

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('api client', () => {
  it('stats는 유저명을 인코딩해 /api/v1/stats로 요청하고 JSON을 돌려준다', async () => {
    const fetchFn = mockFetch(() => json({ username: 'a b' }))
    await expect(getStats('a b')).resolves.toEqual({ username: 'a b' })
    expect(fetchFn.mock.calls[0][0]).toBe('/api/v1/stats/a%20b')
  })

  it('전적 갱신이면 refresh=true를 붙인다', async () => {
    const fetchFn = mockFetch(() => json({}))
    await getStats('player', { refresh: true })
    expect(fetchFn.mock.calls[0][0]).toBe('/api/v1/stats/player?refresh=true')
  })

  it('코멘트는 scope=light로 요청한다', async () => {
    const fetchFn = mockFetch(() => json({ summary: '', highlights: [] }))
    await getComment('player')
    expect(fetchFn.mock.calls[0][0]).toBe('/api/v1/comment/player?scope=light')
  })

  it('백엔드 공통 에러 포맷을 ApiError로 바꾼다', async () => {
    mockFetch(() => json({ error_code: 'USER_NOT_FOUND', message: '없음' }, 404))
    await expect(getStats('ghost')).rejects.toMatchObject({ status: 404, code: 'USER_NOT_FOUND', message: '없음' })
  })

  it('JSON이 아닌 에러 응답은 HTTP 상태로 코드를 만든다', async () => {
    mockFetch(() => Promise.resolve(new Response('<html>', { status: 502, statusText: 'Bad Gateway' })))
    await expect(getStats('player')).rejects.toMatchObject({ status: 502, code: 'HTTP_502' })
  })

  it('503의 Retry-After(초)를 함께 넘기고, 헤더가 없으면 본문의 retry_after_seconds를 쓴다', async () => {
    mockFetch(() => json({ error_code: 'SOURCE_RATE_LIMITED', message: '' }, 503, { 'Retry-After': '60' }))
    await expect(getStats('player')).rejects.toMatchObject({ code: 'SOURCE_RATE_LIMITED', retryAfter: 60 })
    mockFetch(() => json({ error_code: 'LLM_UNAVAILABLE', message: '', retry_after_seconds: 5 }, 503))
    await expect(getComment('player')).rejects.toMatchObject({ code: 'LLM_UNAVAILABLE', retryAfter: 5 })
  })

  it('서버에 닿지 못하면 NETWORK_ERROR', async () => {
    mockFetch(() => Promise.reject(new TypeError('Failed to fetch')))
    await expect(getStats('player')).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' })
  })

  it('취소는 AbortError 그대로 던진다 (에러 화면을 띄우지 않게)', async () => {
    mockFetch(() => Promise.reject(new DOMException('aborted', 'AbortError')))
    await expect(getStats('player')).rejects.toMatchObject({ name: 'AbortError' })
  })

  it('200인데 본문이 JSON이 아니면 BAD_RESPONSE', async () => {
    mockFetch(() => Promise.resolve(new Response('<html>', { status: 200 })))
    await expect(getStats('player')).rejects.toMatchObject({ code: 'BAD_RESPONSE' })
  })
})

describe('parseRetryAfter', () => {
  it('초 숫자, HTTP 날짜, 읽을 수 없는 값', () => {
    const now = Date.parse('2026-12-12T00:00:00Z')
    expect(parseRetryAfter('30', now)).toBe(30)
    expect(parseRetryAfter('Sat, 12 Dec 2026 00:00:10 GMT', now)).toBe(10)
    expect(parseRetryAfter('soon', now)).toBeUndefined()
    expect(parseRetryAfter(null, now)).toBeUndefined()
  })
})

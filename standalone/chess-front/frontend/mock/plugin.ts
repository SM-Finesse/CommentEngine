/*
 * 개발용 가짜 백엔드 — `npm run dev:mock` (vite --mode mock)일 때만 켜진다.
 * 백엔드 없이 화면의 모든 상태를 띄워 보려고, 닉네임으로 상황을 고른다:
 *
 *   newbie     콜드스타트 (코멘트 없음, "N판 남음")
 *   gm         칭호 있는 상위 유저, 시간 제한 3개
 *   ghost      404 USER_NOT_FOUND
 *   nogames    422 NO_METRICS
 *   busy       stats 503 SOURCE_RATE_LIMITED (Retry-After 10)
 *   aidown     코멘트 503 LLM_UNAVAILABLE (Retry-After 8)
 *   aislow     코멘트가 8초 걸림
 *   그 밖      보통 유저 (입력한 닉네임 그대로)
 *
 * 지연: stats 0.5초, 코멘트 2.5초 — 불러오는 중 화면이 보이게.
 */
import type { IncomingMessage, ServerResponse } from 'node:http'
import type { Plugin } from 'vite'
import { COLD_STATS, commentFor, STATS, TITLED_STATS } from '../src/mock/data.ts'

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

function send(res: ServerResponse, status: number, body: unknown, headers: Record<string, string> = {}) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', ...headers })
  res.end(JSON.stringify(body))
}

const error = (code: string, message: string) => ({ error_code: code, message })

const statsFor = (name: string) => {
  const key = name.toLowerCase()
  return key === 'newbie' ? COLD_STATS : key === 'gm' ? TITLED_STATS : { ...STATS, username: name }
}

async function handle(req: IncomingMessage, res: ServerResponse) {
  const url = new URL(req.url ?? '/', 'http://mock')
  const m = /^\/api\/v1\/(stats|comment)\/([^/]+)$/.exec(url.pathname)
  if (!m) return send(res, 404, error('NOT_FOUND', '없는 경로'))
  const [, kind, raw] = m
  const name = decodeURIComponent(raw)
  const key = name.toLowerCase()

  if (!/^[A-Za-z0-9_-]{2,30}$/.test(name)) return send(res, 400, error('INVALID_USERNAME', '닉네임 형식이 아닙니다'))

  if (kind === 'stats') {
    await sleep(500)
    if (key === 'ghost') return send(res, 404, error('USER_NOT_FOUND', '없는 닉네임'))
    if (key === 'nogames') return send(res, 422, error('NO_METRICS', '대국 기록 없음'))
    if (key === 'busy') return send(res, 503, error('SOURCE_RATE_LIMITED', 'Lichess 요청 제한'), { 'Retry-After': '10' })
    const base = statsFor(name)
    const fetchedAt = url.searchParams.get('refresh') === 'true' ? new Date().toISOString() : base.fetched_at
    return send(res, 200, { ...base, fetched_at: fetchedAt })
  }

  if (url.searchParams.get('scope') !== 'light') return send(res, 400, error('INVALID_SCOPE', 'scope=light만 지원'))
  await sleep(key === 'aislow' ? 8000 : 2500)
  if (key === 'aidown') return send(res, 503, error('LLM_UNAVAILABLE', '생성 서버 없음'), { 'Retry-After': '8' })
  if (key === 'newbie') return send(res, 422, error('NO_METRICS', '콜드스타트'))
  return send(res, 200, commentFor(statsFor(name)))
}

export function mockApi(): Plugin {
  return {
    name: 'finesse-chess-mock-api',
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        if (!req.url?.startsWith('/api/')) return next()
        handle(req, res).catch(next)
      })
    },
  }
}

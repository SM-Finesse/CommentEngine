import type { ApiErrorBody, LightCommentResponse, StatsResponse } from './types'

/*
 * 비워 두면 같은 출처(/api/...)로 요청한다 — 개발 중에는 Vite 프록시가, 배포 후에는 Nginx가 백엔드로 넘긴다.
 * 백엔드 CORS로 직접 붙고 싶으면 .env.local에 VITE_API_BASE_URL=http://localhost:8080
 */
const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')

/** 서버에 닿지 못한 경우 status 0, code 'NETWORK_ERROR' */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  /** 503에서 서버가 알려 준 대기 시간(초) — Retry-After 헤더, 없으면 본문의 retry_after_seconds */
  readonly retryAfter?: number

  constructor(status: number, code: string, message: string, retryAfter?: number) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.retryAfter = retryAfter
  }
}

/** Retry-After — 초(숫자) 또는 HTTP 날짜. 읽을 수 없으면 undefined */
export function parseRetryAfter(value: string | null, now = Date.now()): number | undefined {
  if (!value) return undefined
  const v = value.trim()
  if (/^\d+$/.test(v)) return Number(v)
  const at = Date.parse(v)
  return Number.isNaN(at) ? undefined : Math.max(0, Math.ceil((at - now) / 1000))
}

async function request<T>(path: string, signal?: AbortSignal): Promise<T> {
  let res: Response
  try {
    res = await fetch(`${API_BASE}${path}`, { headers: { Accept: 'application/json' }, signal })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(0, 'NETWORK_ERROR', '서버에 연결할 수 없습니다')
  }

  if (!res.ok) {
    /* 백엔드 공통 에러 포맷이 아니면(프록시 502 HTML 등) HTTP 상태만으로 판단 */
    const body = (await res.json().catch(() => null)) as Partial<ApiErrorBody> | null
    const code = typeof body?.error_code === 'string' ? body.error_code : `HTTP_${res.status}`
    throw new ApiError(
      res.status,
      code,
      body?.message ?? res.statusText,
      parseRetryAfter(res.headers.get('Retry-After')) ?? body?.retry_after_seconds,
    )
  }
  try {
    return (await res.json()) as T
  } catch {
    throw new ApiError(res.status, 'BAD_RESPONSE', '응답을 읽을 수 없습니다')
  }
}

const user = (username: string) => encodeURIComponent(username)

/** GET /api/v1/stats/{username} — refresh=true면 백엔드 캐시를 건너뛰고 Lichess를 다시 조회한다(전적 갱신) */
export function getStats(username: string, opts: { refresh?: boolean; signal?: AbortSignal } = {}) {
  const query = opts.refresh ? '?refresh=true' : ''
  return request<StatsResponse>(`/api/v1/stats/${user(username)}${query}`, opts.signal)
}

/** GET /api/v1/comment/{username}?scope=light — LLM이 문장을 만들어 수십 초 걸릴 수 있다 */
export function getComment(username: string, signal?: AbortSignal) {
  return request<LightCommentResponse>(`/api/v1/comment/${user(username)}?scope=light`, signal)
}

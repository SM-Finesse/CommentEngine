import type { ApiError } from '../api/client'

/** 503인데 Retry-After를 안 줬을 때(헤더가 막힌 경우 등) 기다릴 시간 */
const BUSY_WAIT = 5
const MAX_WAIT = 60

/** 이 에러 뒤에 다시 시도하기 전 기다릴 초 — 서버가 알려 준 Retry-After를 따른다 */
export function retryWait(error: ApiError): number {
  const sec = error.retryAfter ?? (error.status === 503 ? BUSY_WAIT : 0)
  return Math.min(Math.max(0, sec), MAX_WAIT)
}

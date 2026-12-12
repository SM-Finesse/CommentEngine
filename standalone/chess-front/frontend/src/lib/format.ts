import type { GameCount, Speed } from '../api/types'

export const SPEED_NAMES: Record<Speed, string> = {
  bullet: '불릿',
  blitz: '블리츠',
  rapid: '래피드',
  classical: '클래식',
}

/** 시간 제한 한 줄 설명 (Lichess 기준: 예상 대국 시간 = 시작 시간 + 40 × 추가 시간) */
export const SPEED_HINTS: Record<Speed, string> = {
  bullet: '3분 미만',
  blitz: '3 ~ 8분',
  rapid: '8 ~ 25분',
  classical: '25분 이상',
}

export function speedName(speed: Speed | null | undefined): string {
  return speed ? SPEED_NAMES[speed] : '—'
}

/** 1,742 처럼 천 단위 쉼표 */
export function formatInt(n: number): string {
  return Math.round(n).toLocaleString('ko-KR')
}

/** +23 · −8 · 0 — 빼기는 하이픈이 아닌 마이너스 기호 */
export function formatSigned(n: number): string {
  const r = Math.round(n)
  if (r > 0) return `+${formatInt(r)}`
  if (r < 0) return `−${formatInt(-r)}`
  return '0'
}

export type Trend = 'up' | 'down' | 'even'

export function trendOf(n: number): Trend {
  const r = Math.round(n)
  return r > 0 ? 'up' : r < 0 ? 'down' : 'even'
}

export interface Rates {
  /** 결과가 난 대국 (승 + 패 + 무) */
  results: number
  win: number
  draw: number
  loss: number
}

/**
 * 승 · 무 · 패 비율(%) — 소수 첫째 자리. 결과가 없으면 null.
 * 셋의 합이 반올림 때문에 100.1이 되지 않게 패는 나머지로 계산한다.
 */
export function rates(count: GameCount): Rates | null {
  const results = count.win + count.loss + count.draw
  if (results <= 0) return null
  const win = round1((count.win / results) * 100)
  const draw = round1((count.draw / results) * 100)
  const loss = round1(Math.max(0, 100 - win - draw))
  return { results, win, draw, loss }
}

const round1 = (n: number) => Math.round(n * 10) / 10

/** 54.2% — 소수 첫째 자리까지, .0은 그대로 둔다 */
export function formatPct(n: number): string {
  return `${n.toFixed(1)}%`
}

/** 2026-11-03 → 2026.11.03 · 읽을 수 없으면 — */
export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return '—'
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}.${p(d.getMonth() + 1)}.${p(d.getDate())}`
}

/** 차트 X축용 짧은 날짜: 2026-11-03 → 26.11.03 (1년치라 해가 바뀌므로 연도를 둔다) */
export function shortDate(ymd: string): string {
  const m = /^\d{2}(\d{2})-(\d{2})-(\d{2})/.exec(ymd)
  return m ? `${m[1]}.${m[2]}.${m[3]}` : ymd
}

/** "3분 전" · "2시간 전" · "5일 전" — 마지막 접속, 받은 시각 */
export function timeAgo(iso: string | null | undefined, now = Date.now()): string {
  if (!iso) return '—'
  const t = Date.parse(iso)
  if (Number.isNaN(t)) return '—'
  const sec = Math.max(0, Math.floor((now - t) / 1000))
  if (sec < 60) return '방금'
  const min = Math.floor(sec / 60)
  if (min < 60) return `${min}분 전`
  const hour = Math.floor(min / 60)
  if (hour < 24) return `${hour}시간 전`
  const day = Math.floor(hour / 24)
  if (day < 30) return `${day}일 전`
  const month = Math.floor(day / 30)
  if (month < 12) return `${month}개월 전`
  return `${Math.floor(day / 365)}년 전`
}

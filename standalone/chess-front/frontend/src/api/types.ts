/*
 * 백엔드 응답 모양 — 칸 이름은 JSON 그대로 snake_case.
 * 자세한 뜻 · 예시 · 에러 코드는 docs/API_명세.md (백엔드와 같이 맞추는 계약)
 */

/** 주력 시간 제한 후보 (변형 · 통신 · 퍼즐 제외) */
export const SPEEDS = ['bullet', 'blitz', 'rapid', 'classical'] as const
export type Speed = (typeof SPEEDS)[number]

/** 시간 제한별 레이팅 — Lichess perfs.<speed> */
export interface PerfStat {
  speed: Speed
  rating: number
  /** 레이팅 편차 (작을수록 확실) */
  rd: number
  /** 최근 약 12판 레이팅 변화 */
  prog: number
  games: number
  /** 아직 판수가 적어 레이팅이 잠정치 */
  provisional: boolean
}

export interface RatingPoint {
  /** YYYY-MM-DD */
  date: string
  rating: number
}

export interface GameCount {
  all: number
  rated: number
  win: number
  loss: number
  draw: number
}

export interface ColdStart {
  /** 결과가 난 대국(승+패+무)이 기준보다 적다 → 코멘트를 부르지 않는다 */
  active: boolean
  games: number
  required: number
}

/** GET /api/v1/stats/{username} */
export interface StatsResponse {
  /** Lichess 표기 그대로 (대소문자 포함) */
  username: string
  /** GM · IM · FM 등, 없으면 null */
  title: string | null
  /** 가입일 (ISO 8601) */
  created_at: string | null
  /** 마지막 접속 (ISO 8601) */
  seen_at: string | null
  count: GameCount
  /** SPEEDS 순서, 한 판이라도 둔 것만 */
  perfs: PerfStat[]
  /** 대국 수가 가장 많은 시간 제한. 한 판도 없으면 null */
  main_speed: Speed | null
  /** main_speed의 레이팅 기록 — 오래된 것부터, 최근 1년 */
  rating_history: RatingPoint[]
  cold_start: ColdStart
  /** 백엔드가 Lichess에서 받은 시각 (ISO 8601) — 캐시면 예전 시각 */
  fetched_at: string
}

export interface Highlight {
  key: string
  label: string
  value_text: string
  sentence: string
}

/** GET /api/v1/comment/{username}?scope=light */
export interface LightCommentResponse {
  summary: string
  /** 화면에 보여 줄 순서 그대로 */
  highlights: Highlight[]
  speed: Speed | null
  attempt_count: number
  source: string
}

/** 백엔드 공통 에러 본문 */
export interface ApiErrorBody {
  error_code: string
  message: string
  retry_after_seconds?: number
}

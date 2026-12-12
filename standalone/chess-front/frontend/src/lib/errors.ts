import type { ApiError } from '../api/client'

/**
 * error_code → 화면 문구. 백엔드 코드는 docs/API_명세.md 표와 같고,
 * NETWORK_ERROR · HTTP_xxx · BAD_RESPONSE는 프론트가 붙이는 코드.
 */
const MESSAGES: Record<string, string> = {
  INVALID_USERNAME: '닉네임 형식이 아닙니다 (영문 · 숫자 · _ · -, 2~30자)',
  USER_NOT_FOUND: 'Lichess에 없는 닉네임입니다',
  NO_METRICS: '대국 기록이 없어 분석할 수 없습니다',
  SOURCE_UNAVAILABLE: 'Lichess에서 전적을 받지 못했습니다',
  SOURCE_RATE_LIMITED: 'Lichess 요청이 많습니다',
  SERVER_BUSY: '지금 분석 요청이 많습니다',
  LLM_UNAVAILABLE: 'AI 코멘트를 지금 만들 수 없습니다',
  LLM_TIMEOUT: 'AI 코멘트 생성 시간이 초과되었습니다',
  LLM_FORMAT: 'AI 코멘트를 만들지 못했습니다',
  NETWORK_ERROR: '서버에 연결할 수 없습니다',
}

const GENERIC = '일시적인 오류가 발생했습니다'

export function errorMessage(error: ApiError): string {
  return MESSAGES[error.code] ?? GENERIC
}

/** 다시 시도해도 결과가 같은 에러 — 다시 시도 버튼 대신 "다른 닉네임" 안내 */
export function isFinal(error: ApiError): boolean {
  return error.code === 'INVALID_USERNAME' || error.code === 'USER_NOT_FOUND' || error.code === 'NO_METRICS'
}

/* 닉네임 제약: 2~30자, 영문 대소문자·숫자·_·- 만 허용 (Lichess 유저명 — 백엔드 INVALID_USERNAME 기준과 같다) */
export const USERNAME_MIN = 2
export const USERNAME_MAX = 30
const USERNAME_CHARS = /^[A-Za-z0-9_-]+$/

export type UsernameError = 'empty' | 'tooShort' | 'tooLong' | 'invalidChars'

export type UsernameResult =
  | { ok: true; value: string }
  | { ok: false; error: UsernameError }

export const USERNAME_MESSAGES: Record<UsernameError, string> = {
  empty: '닉네임을 입력해 주세요',
  tooShort: `닉네임은 ${USERNAME_MIN}자 이상입니다`,
  tooLong: `닉네임은 ${USERNAME_MAX}자 이하입니다`,
  invalidChars: '영문 · 숫자 · _ · - 만 쓸 수 있습니다',
}

/** 앞뒤 공백은 사용자가 의도한 값이 아니므로 잘라낸 뒤 검사한다. 대소문자는 그대로 둔다. */
export function validateUsername(raw: string): UsernameResult {
  const value = raw.trim()
  if (!value) return { ok: false, error: 'empty' }
  if (!USERNAME_CHARS.test(value)) return { ok: false, error: 'invalidChars' }
  if (value.length < USERNAME_MIN) return { ok: false, error: 'tooShort' }
  if (value.length > USERNAME_MAX) return { ok: false, error: 'tooLong' }
  return { ok: true, value }
}

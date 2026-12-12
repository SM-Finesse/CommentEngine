import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/client'
import { errorMessage, isFinal } from './errors'

describe('에러 문구', () => {
  it('아는 코드는 정해진 문구, 모르는 코드는 일반 문구', () => {
    expect(errorMessage(new ApiError(404, 'USER_NOT_FOUND', 'x'))).toBe('Lichess에 없는 닉네임입니다')
    expect(errorMessage(new ApiError(502, 'HTTP_502', 'Bad Gateway'))).toBe('일시적인 오류가 발생했습니다')
  })

  it('서버 message는 화면에 그대로 보이지 않는다 (내부 문구가 새지 않게)', () => {
    expect(errorMessage(new ApiError(500, 'SOMETHING', 'java.lang.NullPointerException'))).not.toContain('java')
  })

  it('닉네임 문제는 다시 시도할 필요가 없다', () => {
    expect(isFinal(new ApiError(404, 'USER_NOT_FOUND', ''))).toBe(true)
    expect(isFinal(new ApiError(422, 'NO_METRICS', ''))).toBe(true)
    expect(isFinal(new ApiError(503, 'LLM_UNAVAILABLE', ''))).toBe(false)
  })
})

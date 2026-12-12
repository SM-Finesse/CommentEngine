import { describe, expect, it } from 'vitest'
import { validateUsername } from './username'

describe('validateUsername', () => {
  it('영문·숫자·_·- 로 된 2~30자를 통과시킨다', () => {
    expect(validateUsername('ExamplePlayer')).toEqual({ ok: true, value: 'ExamplePlayer' })
    expect(validateUsername('knight_42')).toEqual({ ok: true, value: 'knight_42' })
    expect(validateUsername('e4-e5')).toEqual({ ok: true, value: 'e4-e5' })
  })

  it('앞뒤 공백은 잘라내고 대소문자는 보존한다', () => {
    expect(validateUsername('  NewPlayer \t')).toEqual({ ok: true, value: 'NewPlayer' })
  })

  it('길이 경계 — 2자와 30자는 통과, 1자와 31자는 실패', () => {
    expect(validateUsername('ab').ok).toBe(true)
    expect(validateUsername('a'.repeat(30)).ok).toBe(true)
    expect(validateUsername('a')).toEqual({ ok: false, error: 'tooShort' })
    expect(validateUsername('a'.repeat(31))).toEqual({ ok: false, error: 'tooLong' })
  })

  it('비어 있거나 공백뿐이면 empty', () => {
    expect(validateUsername('')).toEqual({ ok: false, error: 'empty' })
    expect(validateUsername('   ')).toEqual({ ok: false, error: 'empty' })
  })

  it('허용되지 않은 문자는 길이보다 먼저 알린다', () => {
    expect(validateUsername('a.b')).toEqual({ ok: false, error: 'invalidChars' })
    expect(validateUsername('한글닉네임')).toEqual({ ok: false, error: 'invalidChars' })
    expect(validateUsername('two words')).toEqual({ ok: false, error: 'invalidChars' })
    expect(validateUsername('!')).toEqual({ ok: false, error: 'invalidChars' })
  })
})

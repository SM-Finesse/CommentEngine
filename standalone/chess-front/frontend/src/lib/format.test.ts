import { describe, expect, it } from 'vitest'
import { formatDate, formatInt, formatPct, formatSigned, rates, shortDate, speedName, timeAgo, trendOf } from './format'

describe('숫자 표기', () => {
  it('천 단위 쉼표와 부호', () => {
    expect(formatInt(1742)).toBe('1,742')
    expect(formatSigned(23)).toBe('+23')
    expect(formatSigned(-8)).toBe('−8')
    expect(formatSigned(0.4)).toBe('0')
    expect(formatSigned(-1500)).toBe('−1,500')
  })

  it('반올림한 값으로 방향을 정한다 — 표기 0이면 even', () => {
    expect(trendOf(3)).toBe('up')
    expect(trendOf(-0.4)).toBe('even')
    expect(trendOf(-2)).toBe('down')
  })

  it('퍼센트는 소수 첫째 자리', () => {
    expect(formatPct(54.2)).toBe('54.2%')
    expect(formatPct(50)).toBe('50.0%')
  })

  it('시간 제한 이름', () => {
    expect(speedName('blitz')).toBe('블리츠')
    expect(speedName(null)).toBe('—')
  })
})

describe('rates', () => {
  it('승 · 무 · 패 비율 — 합이 100을 넘지 않게 패는 나머지', () => {
    expect(rates({ all: 10, rated: 10, win: 1, draw: 1, loss: 1 })).toEqual({ results: 3, win: 33.3, draw: 33.3, loss: 33.4 })
    expect(rates({ all: 120, rated: 100, win: 65, draw: 7, loss: 48 })).toEqual({ results: 120, win: 54.2, draw: 5.8, loss: 40 })
  })

  it('결과가 난 대국이 없으면 null (진행 중 · 취소만 있는 경우)', () => {
    expect(rates({ all: 3, rated: 0, win: 0, draw: 0, loss: 0 })).toBeNull()
  })
})

describe('날짜', () => {
  it('YYYY.MM.DD와 짧은 날짜', () => {
    expect(formatDate('2021-03-05T10:00:00')).toBe('2021.03.05')
    expect(formatDate(null)).toBe('—')
    expect(formatDate('nope')).toBe('—')
    expect(shortDate('2026-11-03')).toBe('26.11.03')
  })

  it('얼마 전', () => {
    const now = Date.parse('2026-12-12T12:00:00Z')
    expect(timeAgo('2026-12-12T11:59:30Z', now)).toBe('방금')
    expect(timeAgo('2026-12-12T11:57:00Z', now)).toBe('3분 전')
    expect(timeAgo('2026-12-12T09:00:00Z', now)).toBe('3시간 전')
    expect(timeAgo('2026-12-07T12:00:00Z', now)).toBe('5일 전')
    expect(timeAgo('2026-09-12T12:00:00Z', now)).toBe('3개월 전')
    expect(timeAgo('2024-12-01T12:00:00Z', now)).toBe('2년 전')
    expect(timeAgo(null, now)).toBe('—')
  })
})

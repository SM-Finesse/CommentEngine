import { describe, expect, it } from 'vitest'
import { indexTicks, niceScale } from './chart'

describe('niceScale', () => {
  it('레이팅 범위를 1·2·5 단위로 감싼다', () => {
    expect(niceScale(1612, 1758)).toEqual({ domain: [1600, 1800], ticks: [1600, 1650, 1700, 1750, 1800] })
  })

  it('맨 위 · 맨 아래 눈금이 범위 끝과 같다', () => {
    const { domain, ticks } = niceScale(1480, 1530)
    expect(ticks[0]).toBe(domain[0])
    expect(ticks[ticks.length - 1]).toBe(domain[1])
    expect(domain[0]).toBeLessThanOrEqual(1480)
    expect(domain[1]).toBeGreaterThanOrEqual(1530)
  })

  it('값이 하나뿐이면 위아래로 한 칸씩', () => {
    const { domain } = niceScale(1500, 1500, 4, 10)
    expect(domain).toEqual([1490, 1510])
  })
})

describe('indexTicks', () => {
  it('처음과 끝을 꼭 넣고 사이는 고르게', () => {
    expect(indexTicks(100, 5)).toEqual([0, 25, 50, 74, 99])
    expect(indexTicks(3, 5)).toEqual([0, 1, 2])
    expect(indexTicks(0)).toEqual([])
  })
})

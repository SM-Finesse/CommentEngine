/** raw 이상인 가장 작은 1·2·5 × 10ⁿ */
function niceStep(raw: number): number {
  const p = 10 ** Math.floor(Math.log10(raw))
  return [1, 2, 5, 10].map((f) => f * p).find((x) => x >= raw) ?? 10 * p
}

/**
 * Y축 범위와 눈금 — 값 범위를 1·2·5 단위 눈금 4칸 안팎으로 감싼다(최소 간격 minStep).
 * Recharts에 범위만 주면 화면 폭 · 글꼴 로딩에 따라 그릴 때마다 눈금이 달라지고 끝 눈금이 빠질 수 있어
 * 눈금까지 정해서 넘긴다 (Finesse QA BUG-05와 같은 문제).
 */
export function niceScale(lo: number, hi: number, count = 4, minStep = 1): { domain: [number, number]; ticks: number[] } {
  const step = Math.max(minStep, niceStep((hi - lo) / count || minStep))
  let a = Math.floor(lo / step) * step
  let b = Math.ceil(hi / step) * step
  if (a === b) {
    a -= step
    b += step
  }
  const ticks: number[] = []
  /* 소수 간격을 더해 가면 0.30000000000000004 같은 값이 생겨 몇 번째 눈금인지로 계산한다 */
  for (let i = 0; a + i * step <= b + step / 2; i++) ticks.push(+(a + i * step).toPrecision(12))
  return { domain: [a, b], ticks }
}

/**
 * X축 눈금으로 쓸 점 번호 — 첫 점과 마지막 점, 그 사이를 고르게 (최대 count개).
 * 날짜 축은 점 사이 간격이 고르지 않아 번호로 고른다.
 */
export function indexTicks(n: number, count = 5): number[] {
  if (n <= 0) return []
  if (n <= count) return Array.from({ length: n }, (_, i) => i)
  const out: number[] = []
  for (let i = 0; i < count; i++) out.push(Math.round((i * (n - 1)) / (count - 1)))
  return [...new Set(out)]
}

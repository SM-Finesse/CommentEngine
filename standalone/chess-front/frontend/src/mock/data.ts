/*
 * 가짜 응답 — 백엔드 없이 화면을 만들고 확인하기 위한 데이터.
 * 시험(src/**\/*.test.tsx)과 개발용 가짜 서버(mock/plugin.ts, npm run dev:mock)가 같이 쓴다.
 * 모양은 docs/API_명세.md와 같다.
 */
import type { LightCommentResponse, RatingPoint, StatsResponse } from '../api/types.ts'

/** 같은 입력이면 같은 그래프가 나오게 — 간단한 선형 합동 난수 */
function seeded(seed: number) {
  let s = seed >>> 0
  return () => {
    s = (s * 1664525 + 1013904223) >>> 0
    return s / 2 ** 32
  }
}

/** 최근 1년 레이팅 기록 — 하루에 한 점이 아니라 대국한 날만 (n개) */
export function ratingHistory(start: number, end: number, n: number, seed = 7, days = 364, today = '2026-12-10'): RatingPoint[] {
  const rand = seeded(seed)
  const last = Date.parse(`${today}T00:00:00Z`)
  const out: RatingPoint[] = []
  let drift = 0
  for (let i = 0; i < n; i++) {
    const t = last - Math.round(((n - 1 - i) / Math.max(1, n - 1)) * days) * 86_400_000
    const base = start + ((end - start) * i) / Math.max(1, n - 1)
    /* 한 판에 오르내리는 만큼 이어지는 흔들림 — 끝점은 정확히 맞춘다 */
    drift = drift * 0.8 + (rand() - 0.5) * 16
    const noise = i === 0 || i === n - 1 ? 0 : Math.round(drift)
    out.push({ date: new Date(t).toISOString().slice(0, 10), rating: Math.round(base + noise) })
  }
  return out
}

export const STATS: StatsResponse = {
  username: 'ExamplePlayer',
  title: null,
  created_at: '2021-03-05T10:12:00Z',
  seen_at: '2026-12-10T09:30:00Z',
  count: { all: 1342, rated: 1288, win: 690, loss: 571, draw: 81 },
  perfs: [
    { speed: 'bullet', rating: 1588, rd: 71, prog: -14, games: 212, provisional: false },
    { speed: 'blitz', rating: 1742, rd: 48, prog: 23, games: 903, provisional: false },
    { speed: 'rapid', rating: 1810, rd: 92, prog: 0, games: 171, provisional: false },
    { speed: 'classical', rating: 1650, rd: 230, prog: 0, games: 4, provisional: true },
  ],
  main_speed: 'blitz',
  rating_history: ratingHistory(1655, 1742, 120),
  cold_start: { active: false, games: 1342, required: 20 },
  fetched_at: '2026-12-10T09:40:00Z',
}

export const COLD_STATS: StatsResponse = {
  username: 'NewPawn',
  title: null,
  created_at: '2026-11-28T08:00:00Z',
  seen_at: '2026-12-09T21:00:00Z',
  count: { all: 9, rated: 7, win: 4, loss: 3, draw: 0 },
  perfs: [{ speed: 'rapid', rating: 1531, rd: 190, prog: 0, games: 7, provisional: true }],
  main_speed: 'rapid',
  rating_history: ratingHistory(1500, 1531, 7, 3, 11),
  cold_start: { active: true, games: 7, required: 20 },
  fetched_at: '2026-12-10T09:40:00Z',
}

export const TITLED_STATS: StatsResponse = {
  ...STATS,
  username: 'SampleMaster',
  title: 'GM',
  count: { all: 18_420, rated: 17_903, win: 11_210, loss: 4_820, draw: 2_390 },
  perfs: [
    { speed: 'bullet', rating: 3012, rd: 45, prog: 12, games: 9_802 },
    { speed: 'blitz', rating: 2911, rd: 46, prog: -6, games: 7_640 },
    { speed: 'rapid', rating: 2705, rd: 120, prog: 0, games: 410 },
  ].map((p) => ({ ...p, speed: p.speed as 'bullet' | 'blitz' | 'rapid', provisional: false })),
  main_speed: 'bullet',
  rating_history: ratingHistory(2950, 3012, 240, 11),
  cold_start: { active: false, games: 18_420, required: 20 },
}

/** 승률 · 무승부 비율 · 주력 레이팅 · 최근 변화 — 칩(chess-api)과 같은 지표 4개, 값은 stats와 맞춘다 */
export function commentFor(stats: StatsResponse): LightCommentResponse {
  const results = stats.count.win + stats.count.loss + stats.count.draw
  const pct = (n: number) => `${(Math.round((n / results) * 1000) / 10).toFixed(1)}%`
  const main = stats.perfs.find((p) => p.speed === stats.main_speed)
  const win = pct(stats.count.win)
  const draw = pct(stats.count.draw)
  const highlights: LightCommentResponse['highlights'] = [
    { key: 'chess_win_rate', label: '승률', value_text: win, sentence: `이긴 대국이 진 대국보다 많은 편입니다 (${win})` },
    { key: 'chess_draw_rate', label: '무승부 비율', value_text: draw, sentence: `대국이 무승부보다 승패로 갈리는 경우가 많습니다 (${draw})` },
  ]
  if (main) {
    const rating = main.rating.toLocaleString('en-US')
    const prog = main.prog > 0 ? `+${main.prog}` : main.prog < 0 ? `−${-main.prog}` : '0'
    highlights.push(
      { key: 'chess_rating', label: '레이팅', value_text: rating, sentence: `레이팅이 시작점(1,500)보다 높은 편입니다 (${rating})` },
      { key: 'chess_rating_trend', label: '최근 레이팅 변화', value_text: prog, sentence: `최근 대국에서 레이팅 흐름이 이어지고 있습니다 (${prog})` },
    )
  }
  return {
    summary: '이번 분석에서 눈에 띄는 점은 승률이 절반을 넘는 편이라는 것입니다. 레이팅은 시작점보다 높은 편이며 최근 흐름도 나쁘지 않습니다.',
    highlights,
    speed: stats.main_speed,
    attempt_count: 1,
    source: 'Lichess',
  }
}

export const COMMENT = commentFor(STATS)

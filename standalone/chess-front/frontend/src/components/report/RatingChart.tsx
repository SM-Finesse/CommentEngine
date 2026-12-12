import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { RatingPoint, Speed } from '../../api/types'
import { indexTicks, niceScale } from '../../lib/chart'
import { formatInt, formatSigned, shortDate, speedName } from '../../lib/format'

const AXIS_TICK = { fill: 'var(--color-muted)', fontSize: 11 }

/** 주력 시간 제한의 레이팅 흐름 (최근 1년) — 눈금은 데이터로 직접 계산해 넘긴다 */
export function RatingChart({ points, speed }: { points: RatingPoint[]; speed: Speed | null }) {
  const title = `레이팅 흐름 · ${speedName(speed)}`
  if (points.length < 2) {
    return (
      <section className="panel" aria-label={title}>
        <h2 className="panel-title">{title}</h2>
        <p className="m-0 px-4 py-6 text-muted">그래프를 그릴 만큼 기록이 없습니다</p>
      </section>
    )
  }

  const ratings = points.map((p) => p.rating)
  const lo = Math.min(...ratings)
  const hi = Math.max(...ratings)
  const { domain, ticks } = niceScale(lo, hi, 4, 10)
  const data = points.map((p, i) => ({ i, date: p.date, rating: p.rating }))
  const xTicks = indexTicks(data.length, 5)
  const first = ratings[0]
  const last = ratings[ratings.length - 1]

  return (
    <section className="panel" aria-label={title}>
      <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1 border-b border-line px-4 py-2.5">
        <h2 className="m-0 text-[13px] font-normal text-muted">{title}</h2>
        <p className="m-0 ml-auto text-[13px] text-muted">
          최고 <b className="num text-hi">{formatInt(hi)}</b> · 최저 <b className="num text-hi">{formatInt(lo)}</b> · 기간 변화{' '}
          <b className="num text-hi">{formatSigned(last - first)}</b>
        </p>
      </div>
      <div className="h-[240px] px-2 pt-3 pb-1" role="img" aria-label={`${title}: ${formatInt(first)}에서 ${formatInt(last)}`}>
        <ResponsiveContainer width="100%" height="100%">
          <LineChart data={data} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
            <CartesianGrid stroke="var(--color-line)" vertical={false} />
            <XAxis
              dataKey="i"
              type="number"
              domain={[0, data.length - 1]}
              ticks={xTicks}
              tickFormatter={(i: number) => shortDate(data[i]?.date ?? '')}
              tick={AXIS_TICK}
              axisLine={{ stroke: 'var(--color-line)' }}
              tickLine={false}
            />
            <YAxis domain={domain} ticks={ticks} tick={AXIS_TICK} axisLine={false} tickLine={false} width={44} interval={0} />
            <Tooltip
              contentStyle={{ background: 'var(--color-panel-2)', border: '1px solid var(--color-line)', borderRadius: 3, color: 'var(--color-hi)' }}
              labelFormatter={(i) => data[Number(i)]?.date ?? ''}
              formatter={(v) => [formatInt(Number(v)), '레이팅']}
            />
            <Line type="monotone" dataKey="rating" stroke="var(--color-blue)" strokeWidth={2} dot={false} isAnimationActive={false} />
          </LineChart>
        </ResponsiveContainer>
      </div>
    </section>
  )
}

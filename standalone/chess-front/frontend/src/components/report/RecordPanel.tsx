import type { GameCount } from '../../api/types'
import { formatInt, formatPct, rates } from '../../lib/format'

/** 승 · 무 · 패 — 막대 하나에 비율, 아래에 판수 */
export function RecordPanel({ count }: { count: GameCount }) {
  const r = rates(count)
  return (
    <section className="panel" aria-labelledby="record-title">
      <h2 id="record-title" className="panel-title">
        승 · 무 · 패
      </h2>
      {r ? (
        <div className="px-4 py-3">
          <div className="flex h-3 overflow-hidden rounded-[2px] bg-line" role="img" aria-label={`승 ${formatPct(r.win)}, 무 ${formatPct(r.draw)}, 패 ${formatPct(r.loss)}`}>
            <span className="bg-green" style={{ width: `${r.win}%` }} />
            <span className="bg-muted" style={{ width: `${r.draw}%` }} />
            <span className="bg-red" style={{ width: `${r.loss}%` }} />
          </div>
          <dl className="m-0 mt-3 grid grid-cols-3 gap-2 text-center">
            {(
              [
                ['승', r.win, count.win, 'text-green'],
                ['무', r.draw, count.draw, 'text-text'],
                ['패', r.loss, count.loss, 'text-red'],
              ] as const
            ).map(([name, pct, n, color]) => (
              <div key={name}>
                <dt className="text-[13px] text-muted">{name}</dt>
                <dd className={`num m-0 text-lg font-bold ${color}`}>{formatPct(pct)}</dd>
                <dd className="num m-0 text-[13px] text-muted">{formatInt(n)}판</dd>
              </div>
            ))}
          </dl>
          <p className="m-0 mt-2 text-[13px] text-muted">결과가 난 대국 {formatInt(r.results)}판 기준</p>
        </div>
      ) : (
        <p className="m-0 px-4 py-3 text-muted">결과가 난 대국이 없습니다</p>
      )}
    </section>
  )
}

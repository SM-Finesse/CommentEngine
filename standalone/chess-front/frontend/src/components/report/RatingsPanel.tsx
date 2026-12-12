import type { PerfStat, Speed } from '../../api/types'
import { formatInt, formatSigned, SPEED_HINTS, SPEED_NAMES, trendOf } from '../../lib/format'

const TREND_CLASS = { up: 'text-green', down: 'text-red', even: 'text-muted' } as const

/** 시간 제한별 레이팅 — 주력은 강조, 잠정치는 ?를 붙인다(Lichess 표기와 같은 뜻) */
export function RatingsPanel({ perfs, main }: { perfs: PerfStat[]; main: Speed | null }) {
  return (
    <section className="panel" aria-labelledby="ratings-title">
      <h2 id="ratings-title" className="panel-title">
        시간 제한별 레이팅
      </h2>
      {perfs.length === 0 ? (
        <p className="m-0 px-4 py-3 text-muted">레이팅이 있는 대국이 없습니다</p>
      ) : (
        <table className="w-full border-collapse text-left">
          <thead className="sr-only">
            <tr>
              <th>시간 제한</th>
              <th>레이팅</th>
              <th>최근 변화</th>
              <th>대국 수</th>
            </tr>
          </thead>
          <tbody>
            {perfs.map((p) => {
              const isMain = p.speed === main
              const trend = trendOf(p.prog)
              return (
                <tr key={p.speed} className={`border-b border-line last:border-b-0 ${isMain ? 'bg-panel-2' : ''}`}>
                  <th scope="row" className="px-4 py-2.5 font-normal">
                    <span className={isMain ? 'text-hi' : ''}>{SPEED_NAMES[p.speed]}</span>
                    {isMain && <span className="ml-1.5 text-[12px] text-orange">주력</span>}
                    <span className="block text-[12px] text-muted">{SPEED_HINTS[p.speed]}</span>
                  </th>
                  <td className="num px-2 py-2.5 text-right text-lg font-bold text-hi">
                    {formatInt(p.rating)}
                    {p.provisional && (
                      <span className="text-muted" title="판수가 적어 잠정 레이팅">
                        ?
                      </span>
                    )}
                  </td>
                  <td className={`num px-2 py-2.5 text-right ${TREND_CLASS[trend]}`} aria-label={`최근 변화 ${formatSigned(p.prog)}`}>
                    {formatSigned(p.prog)}
                  </td>
                  <td className="num px-4 py-2.5 text-right text-[13px] text-muted">{formatInt(p.games)}판</td>
                </tr>
              )
            })}
          </tbody>
        </table>
      )}
    </section>
  )
}

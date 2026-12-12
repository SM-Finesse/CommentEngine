import type { ColdStart } from '../../api/types'

/** 결과가 난 대국이 기준보다 적으면 코멘트 대신 "N판 남음" — 기준(required)은 백엔드가 준다 */
export function ColdStartPanel({ cold }: { cold: ColdStart }) {
  const left = Math.max(0, cold.required - cold.games)
  const pct = cold.required > 0 ? Math.min(100, (cold.games / cold.required) * 100) : 0
  return (
    <section className="panel" aria-labelledby="cold-title">
      <h2 id="cold-title" className="panel-title">
        AI 코멘트
      </h2>
      <div className="px-4 py-4">
        <p className="m-0 mb-3 text-hi">
          대국이 조금 더 쌓이면 코멘트를 만들어 드립니다 — <b className="num text-orange">{left}판</b> 남음
        </p>
        <div
          className="h-2 overflow-hidden rounded-[2px] bg-line"
          role="meter"
          aria-label="코멘트까지 대국 수"
          aria-valuemin={0}
          aria-valuemax={cold.required}
          aria-valuenow={Math.min(cold.games, cold.required)}
        >
          <span className="block h-full bg-orange" style={{ width: `${pct}%` }} />
        </div>
        <p className="num m-0 mt-2 text-[13px] text-muted">
          결과가 난 대국 {cold.games} / {cold.required}판
        </p>
      </div>
    </section>
  )
}

import type { StatsResponse } from '../../api/types'
import { formatDate, formatInt, speedName, timeAgo } from '../../lib/format'

interface Props {
  data: StatsResponse
  refreshing: boolean
  refreshErrorText: string | null
  onRefresh: () => void
  className?: string
}

/** 닉네임 · 칭호 · 가입일 · 마지막 접속 · 주력 시간 제한, 그리고 전적 갱신 */
export function ProfilePanel({ data, refreshing, refreshErrorText, onRefresh, className = '' }: Props) {
  const rows: [string, string][] = [
    ['주력 시간 제한', speedName(data.main_speed)],
    ['전체 대국', `${formatInt(data.count.all)}판`],
    ['가입', formatDate(data.created_at)],
    ['마지막 접속', timeAgo(data.seen_at)],
  ]
  return (
    <section className={`panel ${className}`} aria-labelledby="profile-name">
      <div className="flex items-baseline gap-2 border-b border-line px-4 py-3">
        {data.title && (
          <span className="rounded-[3px] bg-orange px-1.5 text-[13px] font-bold text-bg" title="칭호">
            {data.title}
          </span>
        )}
        <h1 id="profile-name" className="m-0 min-w-0 truncate text-xl font-normal text-hi">
          {data.username}
        </h1>
      </div>
      <dl className="m-0 px-4 py-2">
        {rows.map(([k, v]) => (
          <div key={k} className="flex items-baseline justify-between gap-3 py-1.5">
            <dt className="text-muted">{k}</dt>
            <dd className="m-0 text-hi">{v}</dd>
          </div>
        ))}
      </dl>
      <div className="flex items-center gap-3 border-t border-line px-4 py-3">
        <span className="text-[13px] text-muted" aria-live="polite">
          {refreshing ? '전적을 다시 받는 중…' : `${timeAgo(data.fetched_at)} 받은 전적`}
        </span>
        <button type="button" className="btn-ghost ml-auto" onClick={onRefresh} disabled={refreshing}>
          전적 갱신
        </button>
      </div>
      {refreshErrorText && (
        <p role="alert" className="m-0 border-t border-line px-4 py-2 text-[13px] text-red">
          갱신하지 못했습니다 — {refreshErrorText}. 이전 결과를 보여 줍니다.
        </p>
      )}
    </section>
  )
}

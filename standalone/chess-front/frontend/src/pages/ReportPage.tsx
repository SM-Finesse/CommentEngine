import { useEffect, useRef } from 'react'
import { Brand } from '../components/Brand'
import { RetryButton } from '../components/RetryButton'
import { UsernameForm } from '../components/UsernameForm'
import { AiComment } from '../components/report/AiComment'
import { ColdStartPanel } from '../components/report/ColdStartPanel'
import { ProfilePanel } from '../components/report/ProfilePanel'
import { RatingChart } from '../components/report/RatingChart'
import { RatingsPanel } from '../components/report/RatingsPanel'
import { RecordPanel } from '../components/report/RecordPanel'
import { useLightComment } from '../hooks/useLightComment'
import { useStats } from '../hooks/useStats'
import { errorMessage, isFinal } from '../lib/errors'
import { retryWait } from '../lib/retry'

interface Props {
  username: string
  onBack: () => void
  onSearch: (username: string) => void
  /** 조회에 성공한 닉네임 — 최근 검색에 넣는다 (Lichess 표기 그대로) */
  onFound: (username: string) => void
}

/**
 * 결과 화면. 지표(stats)를 먼저 그리고, 느린 AI 코멘트는 그다음에 받아 채운다.
 * 콜드스타트면 코멘트를 부르지 않는다 (LLM 호출 낭비 방지).
 */
export function ReportPage({ username, onBack, onSearch, onFound }: Props) {
  const stats = useStats(username)
  const data = stats.state.status === 'success' ? stats.state.data : null
  const cold = data?.cold_start.active ?? false
  const comment = useLightComment(username, data && !cold ? stats.dataKey : null)

  /* onFound는 부모가 렌더마다 새로 만든다 — ref로 들고 있어 닉네임이 바뀔 때만 기록한다 */
  const onFoundRef = useRef(onFound)
  useEffect(() => {
    onFoundRef.current = onFound
  })
  const foundName = data?.username
  useEffect(() => {
    if (foundName) onFoundRef.current(foundName)
  }, [foundName])

  return (
    <div className="min-h-screen">
      <header className="mx-auto flex h-[60px] w-[min(1100px,100%-32px)] items-center gap-6 max-[560px]:h-auto max-[560px]:flex-wrap max-[560px]:gap-2 max-[560px]:py-3">
        <Brand onClick={onBack} />
        <div className="ml-auto w-[320px] max-[560px]:ml-0 max-[560px]:w-full">
          <UsernameForm compact onSubmit={onSearch} />
        </div>
      </header>

      <main className="mx-auto mt-[18px] mb-10 w-[min(1100px,100%-32px)]">
        {stats.state.status === 'loading' && (
          <section className="panel flex items-center gap-3.5 px-4 py-[18px]" aria-live="polite">
            <span className="spinner" aria-hidden="true" />
            <p className="m-0">
              <b className="text-hi">{username}</b> 님의 전적을 불러오는 중…
            </p>
          </section>
        )}

        {stats.state.status === 'error' && (
          <section className="panel border-l-[3px] border-red px-4 py-3.5" role="alert">
            <p className="m-0 text-hi">{errorMessage(stats.state.error)}</p>
            <div className="mt-3 flex gap-2">
              {!isFinal(stats.state.error) && <RetryButton key={stats.state.error.code} wait={retryWait(stats.state.error)} onRetry={stats.reload} />}
              <button type="button" className="btn-ghost" onClick={onBack}>
                다른 닉네임 검색
              </button>
            </div>
          </section>
        )}

        {data && (
          <div className="grid grid-cols-[minmax(0,1fr)_320px] items-start gap-4 max-[860px]:grid-cols-1">
            <div className="grid min-w-0 gap-4 max-[860px]:contents">
              {cold ? <ColdStartPanel cold={data.cold_start} /> : <AiComment state={comment} />}
              <RatingChart points={data.rating_history} speed={data.main_speed} />
            </div>
            {/* 좁은 화면에서는 두 줄을 풀어 한 줄로 — 누구의 결과인지(프로필)를 맨 위에 */}
            <div className="grid gap-4 max-[860px]:contents">
              <ProfilePanel
                data={data}
                refreshing={stats.refreshing}
                refreshErrorText={stats.refreshError ? errorMessage(stats.refreshError) : null}
                onRefresh={stats.refresh}
                className="max-[860px]:order-first"
              />
              <RecordPanel count={data.count} />
              <RatingsPanel perfs={data.perfs} main={data.main_speed} />
            </div>
          </div>
        )}
      </main>

      <footer className="mx-auto mb-8 w-[min(1100px,100%-32px)] border-t border-line pt-3 text-[13px] text-muted">
        데이터:{' '}
        <a href="https://lichess.org" target="_blank" rel="noopener noreferrer">
          Lichess
        </a>{' '}
        공개 API · AI 코멘트는 사실과 다를 수 있습니다
      </footer>
    </div>
  )
}

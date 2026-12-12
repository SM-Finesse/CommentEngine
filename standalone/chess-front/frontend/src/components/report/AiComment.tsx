import type { CommentState } from '../../hooks/useLightComment'
import { errorMessage } from '../../lib/errors'
import { retryWait } from '../../lib/retry'
import { RetryButton } from '../RetryButton'

/**
 * AI 총평 + 지표 표(지표 · 값 · 코멘트, 받은 순서 그대로).
 * 응답 글자는 React가 글자로 그리므로 HTML로 해석되지 않는다.
 */
export function AiComment({ state }: { state: CommentState & { retry: () => void } }) {
  if (state.status === 'idle') return null

  if (state.status === 'loading') {
    return (
      <section className="panel flex items-center gap-3.5 px-4 py-[18px]" aria-live="polite">
        <span className="spinner" aria-hidden="true" />
        <p className="m-0">AI 코멘트를 만드는 중… (최대 30초쯤)</p>
      </section>
    )
  }

  if (state.status === 'error') {
    const wait = retryWait(state.error)
    return (
      <section className="panel flex flex-wrap items-center gap-3 border-l-[3px] border-red px-4 py-3.5" role="alert">
        <p className="m-0 text-hi">{errorMessage(state.error)}</p>
        {/* key: 새 에러마다 카운트다운을 처음부터 */}
        <RetryButton key={`${state.error.code}-${wait}`} wait={wait} onRetry={state.retry} className="btn-ghost ml-auto" />
      </section>
    )
  }

  const { summary, highlights } = state.data
  return (
    <div className="grid gap-4" aria-live="polite">
      <section className="panel" aria-labelledby="summary-title">
        <h2 id="summary-title" className="panel-title">
          AI 총평
        </h2>
        <p className="m-0 px-4 pt-3.5 pb-4 leading-[1.8] text-hi">{summary}</p>
      </section>

      {highlights.length > 0 && (
        <section className="panel" aria-labelledby="sheet-title">
          <h2 id="sheet-title" className="panel-title">
            눈에 띄는 지표
          </h2>
          <div className="grid grid-cols-[150px_90px_1fr] gap-x-4 border-b border-line px-4 py-2.5 text-[13px] text-muted max-[560px]:hidden" aria-hidden="true">
            <span>지표</span>
            <span className="text-right">값</span>
            <span>코멘트</span>
          </div>
          <ol className="m-0 list-none p-0">
            {highlights.map((h) => (
              <li
                key={h.key}
                className="grid grid-cols-[150px_90px_1fr] items-baseline gap-x-4 border-b border-line px-4 py-3 last:border-b-0 hover:bg-panel-2 max-[560px]:grid-cols-[1fr_auto] max-[560px]:gap-y-1.5"
              >
                <p className="m-0 text-hi">{h.label}</p>
                <p className="num m-0 text-right text-lg font-bold whitespace-nowrap text-orange">{h.value_text}</p>
                <p className="m-0 leading-[1.65] max-[560px]:col-span-2">{h.sentence}</p>
              </li>
            ))}
          </ol>
        </section>
      )}
    </div>
  )
}

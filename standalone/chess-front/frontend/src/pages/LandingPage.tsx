import { Brand } from '../components/Brand'
import { DecorBoard } from '../components/DecorBoard'
import { RecentSearches } from '../components/RecentSearches'
import { UsernameForm } from '../components/UsernameForm'

interface Props {
  onAnalyze: (username: string) => void
  initialUsername?: string
  recent: string[]
  onRemoveRecent: (name: string) => void
}

const STEPS = [
  ['전적', 'Lichess 공개 API에서 시간 제한별 레이팅과 승 · 무 · 패를 받아 옵니다'],
  ['지표', '승률 · 무승부 비율 · 레이팅 · 최근 레이팅 변화를 계산합니다'],
  ['코멘트', 'AI가 눈에 띄는 점을 문장으로 정리합니다 (최대 30초쯤)'],
] as const

export function LandingPage({ onAnalyze, initialUsername = '', recent, onRemoveRecent }: Props) {
  return (
    <div className="min-h-screen">
      <header className="mx-auto flex h-[60px] w-[min(1100px,100%-32px)] items-center">
        <Brand />
      </header>

      <main className="mx-auto mt-6 mb-10 grid w-[min(1100px,100%-32px)] grid-cols-[1fr_auto] items-start gap-6 max-[860px]:grid-cols-1">
        <div className="grid gap-4">
          <section className="panel p-6 max-[560px]:p-4">
            <h1 className="m-0 mb-2 text-[26px] font-normal text-hi">체스 전적 요약 · AI 코멘트</h1>
            <p className="m-0 mb-5 leading-relaxed">Lichess 닉네임을 넣으면 최근 전적을 분석해 지표와 짧은 코멘트로 보여 드립니다.</p>
            <UsernameForm onSubmit={onAnalyze} initialValue={initialUsername} />
            <RecentSearches names={recent} onPick={onAnalyze} onRemove={onRemoveRecent} />
          </section>

          <section className="panel" aria-labelledby="how-title">
            <h2 id="how-title" className="panel-title">이렇게 분석합니다</h2>
            <ol className="m-0 list-none p-0">
              {STEPS.map(([name, text], i) => (
                <li key={name} className="grid grid-cols-[28px_80px_1fr] items-baseline gap-3 border-b border-line px-4 py-3 last:border-b-0 max-[560px]:grid-cols-[28px_1fr]">
                  <span className="num text-[13px] text-muted">{i + 1}</span>
                  <span className="text-hi">{name}</span>
                  <span className="leading-relaxed max-[560px]:col-start-2">{text}</span>
                </li>
              ))}
            </ol>
          </section>
        </div>

        <aside className="grid gap-4 max-[860px]:hidden">
          <DecorBoard size={40} />
          <p className="m-0 text-[13px] text-muted">
            데이터:{' '}
            <a href="https://lichess.org" target="_blank" rel="noopener noreferrer">
              Lichess
            </a>{' '}
            공개 API · 최근 검색은 이 브라우저에만 남습니다
          </p>
        </aside>
      </main>
    </div>
  )
}

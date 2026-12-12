import { lazy, Suspense, useState } from 'react'
import { addRecent, readRecent, removeRecent } from './lib/recent'
import { LandingPage } from './pages/LandingPage'

/* 결과 화면은 차트 라이브러리를 끌고 오므로 따로 나눠, 랜딩 첫 로딩을 가볍게 둔다 */
const ReportPage = lazy(() => import('./pages/ReportPage').then((m) => ({ default: m.ReportPage })))

function App() {
  /* 라우터 없이 화면 두 개 — username이 null이면 랜딩, 있으면 결과 화면 */
  const [username, setUsername] = useState<string | null>(null)
  /* 결과 화면에서 돌아왔을 때 방금 넣은 닉네임을 다시 치지 않도록 */
  const [lastUsername, setLastUsername] = useState('')
  const [recent, setRecent] = useState(readRecent)

  const analyze = (name: string) => {
    setUsername(name)
    setLastUsername(name)
    window.scrollTo({ top: 0 })
  }

  return username ? (
    <Suspense fallback={<div className="min-h-screen" />}>
      <ReportPage
        /* 헤더 검색으로 유저가 바뀌면 코멘트 상태까지 새로 시작한다 */
        key={username}
        username={username}
        onBack={() => setUsername(null)}
        onSearch={analyze}
        onFound={(name) => setRecent((list) => addRecent(list, name))}
      />
    </Suspense>
  ) : (
    <LandingPage
      onAnalyze={analyze}
      initialUsername={lastUsername}
      recent={recent}
      onRemoveRecent={(name) => setRecent((list) => removeRecent(list, name))}
    />
  )
}

export default App

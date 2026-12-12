import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { COLD_STATS, COMMENT, STATS, TITLED_STATS } from '../mock/data'
import { ReportPage } from './ReportPage'

type Route = (path: string) => Response | Promise<Response>

const json = (body: unknown, status = 200, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } })

/** 경로마다 응답을 정하는 가짜 fetch — 부른 경로도 기록한다 */
function mockApi(route: Route) {
  const calls: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL) => {
      const path = String(input)
      calls.push(path)
      return route(path)
    }),
  )
  return calls
}

const okRoute: Route = (path) => (path.startsWith('/api/v1/stats/') ? json(STATS) : json(COMMENT))

function renderPage(username = 'ExamplePlayer') {
  const props = { onBack: vi.fn(), onSearch: vi.fn(), onFound: vi.fn() }
  render(<ReportPage username={username} {...props} />)
  return props
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('ReportPage', () => {
  it('지표를 먼저 그리고, 그다음 AI 코멘트를 받아 받은 순서대로 채운다', async () => {
    const calls = mockApi(okRoute)
    const { onFound } = renderPage()

    expect(screen.getByText(/전적을 불러오는 중/)).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'ExamplePlayer' })).toBeInTheDocument()
    expect(onFound).toHaveBeenCalledWith('ExamplePlayer')

    /* 지표: 승률 막대, 시간 제한별 레이팅(주력 강조, 잠정치 ?) */
    expect(screen.getByRole('img', { name: '승 51.4%, 무 6.0%, 패 42.6%' })).toBeInTheDocument()
    const ratings = screen.getByRole('region', { name: '시간 제한별 레이팅' })
    expect(within(ratings).getByText('주력')).toBeInTheDocument()
    expect(within(ratings).getByTitle('판수가 적어 잠정 레이팅')).toBeInTheDocument()
    expect(within(ratings).getByText('−14')).toBeInTheDocument()

    /* 코멘트 */
    expect(screen.getByText(/AI 코멘트를 만드는 중/)).toBeInTheDocument()
    expect(await screen.findByText(COMMENT.summary)).toBeInTheDocument()
    const rows = within(screen.getByRole('region', { name: '눈에 띄는 지표' })).getAllByRole('listitem')
    expect(rows.map((r) => r.firstChild?.textContent)).toEqual(['승률', '무승부 비율', '레이팅', '최근 레이팅 변화'])

    expect(calls).toEqual(['/api/v1/stats/ExamplePlayer', '/api/v1/comment/ExamplePlayer?scope=light'])
  })

  it('AI 문장은 HTML로 해석하지 않고 글자 그대로 보인다', async () => {
    mockApi((path) => (path.includes('/stats/') ? json(STATS) : json({ ...COMMENT, summary: '<img src=x onerror=alert(1)>' })))
    renderPage()
    expect(await screen.findByText('<img src=x onerror=alert(1)>')).toBeInTheDocument()
    expect(document.querySelector('img[src="x"]')).toBeNull()
  })

  it('콜드스타트면 코멘트를 부르지 않고 남은 판수를 보여 준다', async () => {
    const calls = mockApi(() => json(COLD_STATS))
    renderPage('NewPawn')
    expect(await screen.findByText('13판')).toBeInTheDocument()
    expect(screen.getByRole('meter', { name: '코멘트까지 대국 수' })).toHaveAttribute('aria-valuenow', '7')
    expect(calls).toEqual(['/api/v1/stats/NewPawn'])
  })

  it('칭호가 있으면 이름 앞에 붙인다', async () => {
    mockApi((path) => (path.includes('/stats/') ? json(TITLED_STATS) : json(COMMENT)))
    renderPage('SampleMaster')
    expect(await screen.findByTitle('칭호')).toHaveTextContent('GM')
  })

  it('없는 닉네임이면 다시 시도 대신 다른 닉네임 검색만 보인다', async () => {
    mockApi(() => json({ error_code: 'USER_NOT_FOUND', message: 'x' }, 404))
    const { onBack } = renderPage('ghost')
    expect(await screen.findByText('Lichess에 없는 닉네임입니다')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /다시 시도/ })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '다른 닉네임 검색' }))
    expect(onBack).toHaveBeenCalled()
  })

  it('Lichess 요청 제한이면 Retry-After 동안 다시 시도를 잠근다', async () => {
    mockApi(() => json({ error_code: 'SOURCE_RATE_LIMITED', message: '' }, 503, { 'Retry-After': '10' }))
    renderPage()
    expect(await screen.findByText('Lichess 요청이 많습니다')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '10초 뒤 다시 시도' })).toBeDisabled()
  })

  it('stats 다시 시도는 같은 주소로 한 번 더 부른다', async () => {
    let n = 0
    const calls = mockApi((path) => {
      if (path.includes('/stats/')) return n++ === 0 ? json({ error_code: 'SOURCE_UNAVAILABLE', message: '' }, 502) : json(STATS)
      return json(COMMENT)
    })
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: '다시 시도' }))
    expect(await screen.findByRole('heading', { name: 'ExamplePlayer' })).toBeInTheDocument()
    expect(calls.filter((c) => c.includes('/stats/'))).toHaveLength(2)
  })

  it('코멘트만 실패하면 지표는 그대로 두고 코멘트 칸에서 다시 시도한다', async () => {
    let n = 0
    const calls = mockApi((path) => {
      if (path.includes('/stats/')) return json(STATS)
      return n++ === 0 ? json({ error_code: 'LLM_TIMEOUT', message: '' }, 504) : json(COMMENT)
    })
    renderPage()
    expect(await screen.findByText('AI 코멘트 생성 시간이 초과되었습니다')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'ExamplePlayer' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByText(COMMENT.summary)).toBeInTheDocument()
    expect(calls.filter((c) => c.includes('/stats/'))).toHaveLength(1)
  })

  it('전적 갱신은 refresh=true로 부르고, 갱신 중에도 이전 결과를 보여 준다', async () => {
    let release: (r: Response) => void = () => {}
    const calls = mockApi((path) => {
      if (path.includes('refresh=true')) return new Promise<Response>((r) => (release = r))
      return path.includes('/stats/') ? json(STATS) : json(COMMENT)
    })
    renderPage()
    await screen.findByText(COMMENT.summary)
    await userEvent.click(screen.getByRole('button', { name: '전적 갱신' }))
    expect(screen.getByText('전적을 다시 받는 중…')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'ExamplePlayer' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '전적 갱신' })).toBeDisabled()

    release(json({ ...STATS, fetched_at: new Date().toISOString() }))
    await waitFor(() => expect(screen.getByText('방금 받은 전적')).toBeInTheDocument())
    expect(calls).toContain('/api/v1/stats/ExamplePlayer?refresh=true')
  })

  it('전적 갱신이 실패하면 이전 결과를 남기고 알린다', async () => {
    mockApi((path) => {
      if (path.includes('refresh=true')) return json({ error_code: 'SOURCE_UNAVAILABLE', message: '' }, 502)
      return path.includes('/stats/') ? json(STATS) : json(COMMENT)
    })
    renderPage()
    await screen.findByText(COMMENT.summary)
    await userEvent.click(screen.getByRole('button', { name: '전적 갱신' }))
    expect(await screen.findByText(/갱신하지 못했습니다 — Lichess에서 전적을 받지 못했습니다/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'ExamplePlayer' })).toBeInTheDocument()
  })

  it('헤더 검색과 이름 누르기', async () => {
    mockApi(okRoute)
    const { onSearch, onBack } = renderPage()
    await userEvent.type(screen.getByRole('textbox', { name: 'Lichess 닉네임' }), 'other_one{Enter}')
    expect(onSearch).toHaveBeenCalledWith('other_one')
    await userEvent.click(screen.getByRole('button', { name: '처음 화면으로' }))
    expect(onBack).toHaveBeenCalled()
  })
})

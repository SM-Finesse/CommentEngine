import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { COMMENT, STATS } from './mock/data'

const json = (body: unknown) => new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('App', () => {
  it('랜딩 → 결과 → 처음 화면으로 돌아오면 닉네임과 최근 검색이 남아 있다', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => (String(input).includes('/stats/') ? json(STATS) : json(COMMENT))),
    )
    render(<App />)

    await userEvent.type(screen.getByLabelText('Lichess 닉네임'), 'exampleplayer{Enter}')
    /* 최근 검색에는 입력한 글자가 아니라 Lichess 표기(대소문자) 그대로 남는다 */
    expect(await screen.findByRole('heading', { name: 'ExamplePlayer' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '처음 화면으로' }))
    expect(screen.getByLabelText('Lichess 닉네임')).toHaveValue('exampleplayer')
    expect(screen.getByRole('button', { name: 'ExamplePlayer' })).toBeInTheDocument()
    expect(JSON.parse(localStorage.getItem('finesse-chess.recent') ?? '[]')).toEqual(['ExamplePlayer'])
  })
})

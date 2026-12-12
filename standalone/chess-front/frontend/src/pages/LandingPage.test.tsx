import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { LandingPage } from './LandingPage'

function setup(recent: string[] = []) {
  const onAnalyze = vi.fn()
  const onRemoveRecent = vi.fn()
  render(<LandingPage onAnalyze={onAnalyze} recent={recent} onRemoveRecent={onRemoveRecent} />)
  return { onAnalyze, onRemoveRecent, input: screen.getByLabelText('Lichess 닉네임') }
}

describe('LandingPage', () => {
  it('닉네임을 넣고 분석하기를 누르면 앞뒤 공백을 뗀 닉네임으로 분석한다', async () => {
    const { onAnalyze, input } = setup()
    await userEvent.type(input, '  Knight_42 ')
    await userEvent.click(screen.getByRole('button', { name: '분석하기' }))
    expect(onAnalyze).toHaveBeenCalledWith('Knight_42')
  })

  it('Enter로도 분석한다', async () => {
    const { onAnalyze, input } = setup()
    await userEvent.type(input, 'e4-e5{Enter}')
    expect(onAnalyze).toHaveBeenCalledWith('e4-e5')
  })

  it('형식이 틀리면 요청하지 않고 이유를 보여 주며, 고치기 시작하면 지운다', async () => {
    const { onAnalyze, input } = setup()
    await userEvent.click(screen.getByRole('button', { name: '분석하기' }))
    expect(screen.getByText('닉네임을 입력해 주세요')).toBeInTheDocument()
    expect(input).toHaveAttribute('aria-invalid', 'true')

    await userEvent.type(input, 'a.b{Enter}')
    expect(screen.getByText('영문 · 숫자 · _ · - 만 쓸 수 있습니다')).toBeInTheDocument()
    expect(onAnalyze).not.toHaveBeenCalled()

    await userEvent.type(input, 'x')
    expect(screen.queryByText('영문 · 숫자 · _ · - 만 쓸 수 있습니다')).not.toBeInTheDocument()
    expect(input).not.toHaveAttribute('aria-invalid')
  })

  it('최근 검색을 누르면 바로 분석하고, ×로 지운다', async () => {
    const { onAnalyze, onRemoveRecent } = setup(['Alpha', 'Beta'])
    await userEvent.click(screen.getByRole('button', { name: 'Beta' }))
    expect(onAnalyze).toHaveBeenCalledWith('Beta')
    await userEvent.click(screen.getByRole('button', { name: 'Alpha 최근 검색에서 지우기' }))
    expect(onRemoveRecent).toHaveBeenCalledWith('Alpha')
  })

  it('최근 검색이 없으면 그 칸을 그리지 않는다', () => {
    setup([])
    expect(screen.queryByRole('region', { name: '최근 검색' })).not.toBeInTheDocument()
  })
})

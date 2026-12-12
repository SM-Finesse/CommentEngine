import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { RetryButton } from './RetryButton'

afterEach(() => {
  vi.useRealTimers()
})

describe('RetryButton', () => {
  it('기다릴 시간이 있으면 잠겨 있다가 초가 다 지나면 풀린다', () => {
    vi.useFakeTimers()
    const onRetry = vi.fn()
    render(<RetryButton wait={3} onRetry={onRetry} />)
    expect(screen.getByRole('button', { name: '3초 뒤 다시 시도' })).toBeDisabled()
    act(() => {
      vi.advanceTimersByTime(3100)
    })
    expect(screen.getByRole('button', { name: '다시 시도' })).toBeEnabled()
  })

  it('기다릴 시간이 없으면 바로 누를 수 있고, 저절로 다시 부르지 않는다', async () => {
    const onRetry = vi.fn()
    render(<RetryButton wait={0} onRetry={onRetry} />)
    expect(onRetry).not.toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(onRetry).toHaveBeenCalledTimes(1)
  })
})

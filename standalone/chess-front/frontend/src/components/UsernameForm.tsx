import { useId, useState, type FormEvent } from 'react'
import { USERNAME_MAX, USERNAME_MESSAGES, validateUsername, type UsernameError } from '../lib/username'

interface Props {
  onSubmit: (username: string) => void
  initialValue?: string
  /** 결과 화면 헤더용 — 라벨을 숨기고 한 줄로 */
  compact?: boolean
  label?: string
  submitLabel?: string
}

/** 닉네임 입력 — 형식이 틀리면 요청하지 않고 바로 아래에 이유를 보여 준다 */
export function UsernameForm({ onSubmit, initialValue = '', compact = false, label = 'Lichess 닉네임', submitLabel = '분석하기' }: Props) {
  const id = useId()
  const [value, setValue] = useState(initialValue)
  const [error, setError] = useState<UsernameError | null>(null)

  const submit = (e: FormEvent) => {
    e.preventDefault()
    const r = validateUsername(value)
    if (!r.ok) {
      setError(r.error)
      return
    }
    setError(null)
    setValue(r.value)
    onSubmit(r.value)
  }

  const hintId = `${id}-hint`
  return (
    <form onSubmit={submit} noValidate autoComplete="off" role="search" className={compact ? 'w-full' : 'w-full'}>
      <label htmlFor={id} className={compact ? 'sr-only' : 'mb-2.5 block text-hi'}>
        {label}
      </label>
      <div className="flex gap-2 max-[560px]:flex-col">
        <input
          id={id}
          className={`input flex-1 ${compact ? 'py-1.5 text-sm' : ''}`}
          type="text"
          spellCheck={false}
          autoCapitalize="off"
          placeholder={compact ? '다른 닉네임 검색' : '닉네임'}
          maxLength={USERNAME_MAX + 10}
          value={value}
          aria-invalid={error ? true : undefined}
          aria-describedby={hintId}
          onChange={(e) => {
            setValue(e.target.value)
            if (error) setError(null)
          }}
        />
        <button type="submit" className={`btn ${compact ? 'py-1.5 text-sm' : 'max-[560px]:py-2.5'}`}>
          {compact ? '검색' : submitLabel}
        </button>
      </div>
      <p id={hintId} aria-live="polite" className={`m-0 text-[13px] text-red ${compact ? (error ? 'mt-1' : 'sr-only') : 'mt-2 min-h-[1.2em]'}`}>
        {error ? USERNAME_MESSAGES[error] : ''}
      </p>
    </form>
  )
}

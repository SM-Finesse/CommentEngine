interface Props {
  names: string[]
  onPick: (name: string) => void
  onRemove: (name: string) => void
}

/** 최근 검색 — 조회에 성공한 닉네임만 이 브라우저에 남는다 */
export function RecentSearches({ names, onPick, onRemove }: Props) {
  if (names.length === 0) return null
  return (
    <section aria-label="최근 검색" className="mt-2">
      <p className="m-0 mb-2 text-[13px] text-muted">최근 검색</p>
      <ul className="m-0 flex list-none flex-wrap gap-2 p-0">
        {names.map((name) => (
          <li key={name} className="flex items-center rounded-[3px] border border-line bg-panel-2">
            <button type="button" className="cursor-pointer border-0 bg-transparent py-1 pr-1 pl-3 text-sm text-hi hover:text-blue-hi" onClick={() => onPick(name)}>
              {name}
            </button>
            <button
              type="button"
              aria-label={`${name} 최근 검색에서 지우기`}
              className="cursor-pointer border-0 bg-transparent px-2 py-1 text-muted hover:text-red"
              onClick={() => onRemove(name)}
            >
              ×
            </button>
          </li>
        ))}
      </ul>
    </section>
  )
}

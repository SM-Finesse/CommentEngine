/** 왼쪽 위 이름 — 누르면 처음 화면 */
export function Brand({ onClick }: { onClick?: () => void }) {
  const inner = (
    <>
      <span className="piece text-[26px] text-hi" aria-hidden="true">
        ♞&#xFE0E;
      </span>
      <span className="text-[24px] text-hi">Finesse</span>
      <span className="text-[24px] text-muted">Chess</span>
    </>
  )
  if (!onClick) return <span className="inline-flex items-center gap-2">{inner}</span>
  return (
    <button type="button" onClick={onClick} className="inline-flex cursor-pointer items-center gap-2 border-0 bg-transparent p-0" aria-label="처음 화면으로">
      {inner}
    </button>
  )
}

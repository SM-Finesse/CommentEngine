/* 꾸밈용 판 — 1.e4 e5 2.Nf3 Nc6 3.Bc4 Nf6 뒤 모양. 화면 읽기 프로그램에는 숨긴다 */
const PIECES: [row: number, col: number, piece: string, white: boolean][] = [
  [1, 1, '♜', false], [1, 3, '♝', false], [1, 4, '♛', false], [1, 5, '♚', false], [1, 6, '♝', false], [1, 8, '♜', false],
  [2, 1, '♟', false], [2, 2, '♟', false], [2, 3, '♟', false], [2, 4, '♟', false], [2, 6, '♟', false], [2, 7, '♟', false], [2, 8, '♟', false],
  [3, 3, '♞', false], [3, 6, '♞', false],
  [4, 5, '♟', false],
  [5, 3, '♗', true], [5, 5, '♙', true],
  [6, 6, '♘', true],
  [7, 1, '♙', true], [7, 2, '♙', true], [7, 3, '♙', true], [7, 4, '♙', true], [7, 6, '♙', true], [7, 7, '♙', true], [7, 8, '♙', true],
  [8, 1, '♖', true], [8, 2, '♘', true], [8, 3, '♗', true], [8, 4, '♕', true], [8, 5, '♔', true], [8, 8, '♖', true],
]

export function DecorBoard({ size = 40 }: { size?: number }) {
  return (
    <div
      aria-hidden="true"
      className="grid shadow-[0_2px_2px_0_rgb(0_0_0/0.14),0_1px_5px_0_rgb(0_0_0/0.12)]"
      style={{
        gridTemplateColumns: `repeat(8, ${size}px)`,
        gridTemplateRows: `repeat(8, ${size}px)`,
        width: size * 8,
        /* 왼쪽 위(a8)와 오른쪽 아래(h1)가 밝은 칸 */
        background: `repeating-conic-gradient(var(--color-sq-dark) 0 25%, var(--color-sq-light) 0 50%) 0 0 / ${size * 2}px ${size * 2}px`,
      }}
    >
      {PIECES.map(([r, c, p, white]) => (
        <span
          key={`${r}-${c}`}
          className="piece grid place-items-center"
          style={{
            gridArea: `${r} / ${c}`,
            fontSize: size * 0.75,
            color: white ? '#fff' : '#1b1b1b',
            textShadow: white ? '0 0 1px #000, 0 0 1px #000, 0 1px 1px #000' : undefined,
          }}
        >
          {p}
          {'︎'}
        </span>
      ))}
    </div>
  )
}

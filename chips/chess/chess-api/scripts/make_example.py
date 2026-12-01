"""실제 Lichess 를 한 번 불러 엔진 요청 JSON 예시를 만든다 (1일차 끝 기준, 2일차 PR 설명용).

실행: chips/chess/chess-api 폴더에서
    python -m scripts.make_example <lichess 유저명> [저장할 파일]
유저명은 화면에만 쓰이고 JSON 에는 들어가지 않는다. PR 에 붙일 때도 유저명은 적지 않는다.
"""
import json
import sys
from pathlib import Path

from app import lichess
from app.items import build_light_request
from app.metrics import compute


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    stats = lichess.fetch_user(sys.argv[1])
    metrics, speed = compute(stats)
    text = json.dumps(build_light_request(metrics, speed).model_dump(mode="json", exclude_none=True),
                      ensure_ascii=False, indent=2)
    if len(sys.argv) >= 3:
        Path(sys.argv[2]).write_text(text + "\n", encoding="utf-8")   # PowerShell Out-File 은 한글이 깨질 수 있음
        print(f"저장: {sys.argv[2]}")
    else:
        print(text)
    return 0


if __name__ == "__main__":
    sys.exit(main())

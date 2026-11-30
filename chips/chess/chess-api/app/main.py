"""체스 칩 서비스 (FastAPI).

실행: chips/chess/chess-api 폴더에서  python -m uvicorn app.main:app --port 8093

경로는 테트리스 칩(/api/**)과 겹치지 않게 /chess/api 로 시작한다.
  GET /chess/api/health
  GET /chess/api/engine-request/{username}  Lichess 에서 받아 만든 엔진 요청 JSON (1일차: 엔진은 부르지 않음)

에러 ({error_code, message})
  404 USER_NOT_FOUND       Lichess 404·닫힌 계정
  422 NO_METRICS           대국 기록이 없어 지표를 하나도 만들 수 없음
  503 SOURCE_RATE_LIMITED  Lichess 429 (+Retry-After: 60)
  502 SOURCE_UNAVAILABLE   Lichess 타임아웃·연결 실패·5xx·형식 오류
"""
import re

from fastapi import FastAPI
from fastapi.responses import JSONResponse

from app import lichess
from app.items import build_light_request
from app.metrics import compute

app = FastAPI(title="chess-api")

USERNAME_RE = re.compile(r"^[A-Za-z0-9_-]{2,30}$")   # Lichess 유저명 규칙


def _error(status: int, code: str, message: str, headers: dict | None = None) -> JSONResponse:
    return JSONResponse(status_code=status, content={"error_code": code, "message": message}, headers=headers)


@app.get("/chess/api/health")
def health():
    return {"status": "ok"}


@app.get("/chess/api/engine-request/{username}")
def engine_request(username: str):
    if not USERNAME_RE.match(username):
        return _error(400, "INVALID_USERNAME", "유저명 형식이 아닙니다")
    try:
        stats = lichess.fetch_user(username)
    except lichess.UserNotFound as e:
        return _error(404, "USER_NOT_FOUND", str(e))
    except lichess.RateLimited as e:
        return _error(503, "SOURCE_RATE_LIMITED", str(e), {"Retry-After": "60"})
    except lichess.LichessError as e:
        return _error(502, "SOURCE_UNAVAILABLE", str(e))
    metrics, speed = compute(stats)
    if not metrics:
        return _error(422, "NO_METRICS", "대국 기록이 없어 지표를 만들 수 없습니다")
    return build_light_request(metrics, speed).model_dump(mode="json", exclude_none=True)

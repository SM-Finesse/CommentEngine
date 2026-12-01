"""체스 칩 서비스 (FastAPI).

실행: chips/chess/chess-api 폴더에서  python -m uvicorn app.main:app --port 8093

경로는 테트리스 칩(/api/**)과 겹치지 않게 /chess/api 로 시작한다.
  GET /chess/api/health
  GET /chess/api/comment/{username}         Lichess → 지표 → 엔진 POST /v1/comments/light → 화면 응답
  GET /chess/api/engine-request/{username}  엔진에 보낼 요청 JSON (엔진은 부르지 않음 — QA용, 엔진이 죽어도 200)

에러 ({error_code, message})
  400 INVALID_USERNAME     유저명 형식이 아님
  404 USER_NOT_FOUND       Lichess 404·닫힌 계정
  422 NO_METRICS           대국 기록이 없어 지표를 하나도 만들 수 없음
  502 SOURCE_UNAVAILABLE   Lichess 타임아웃·연결 실패·5xx·형식 오류
  503 SOURCE_RATE_LIMITED  Lichess 429 (+Retry-After: 60)
  comment 만 (엔진 에러, 테트리스 칩과 같은 규칙 — 2일차 지침 2.3):
  503 LLM_UNAVAILABLE      엔진 503 (Retry-After 는 엔진 값, 없으면 5) · 엔진 연결 안 됨 (Retry-After: 5)
  504 LLM_TIMEOUT          엔진 504
  502 LLM_FORMAT           엔진 502·그 밖 5xx·200인데 JSON 아님
  500 INTERNAL_ERROR       엔진 400 등 4xx — 칩이 계약을 어긴 것 (logging.error)
엔진이 에러로 답한 것은 다시 부르지 않는다 (엔진 안에서 이미 다시 시도함).
"""
import logging
import re

import httpx
from fastapi import FastAPI
from fastapi.responses import JSONResponse

from app import engine, lichess
from app.contract import Item, LightRequest
from app.items import build_light_request, fallback_sentence
from app.metrics import compute

logger = logging.getLogger("chess-api")
logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")

app = FastAPI(title="chess-api")

USERNAME_RE = re.compile(r"^[A-Za-z0-9_-]{2,30}$")   # Lichess 유저명 규칙
FALLBACK_SUMMARY = "체스 전적에서 눈에 띄는 점을 정리했습니다."   # 숫자·유저명 없음
SOURCE = "Lichess"
DEFAULT_ENGINE_RETRY_AFTER = "5"


def _error(status: int, code: str, message: str, headers: dict | None = None) -> JSONResponse:
    return JSONResponse(status_code=status, content={"error_code": code, "message": message}, headers=headers)


def _engine_client() -> httpx.Client | None:
    """엔진 HTTP 클라이언트. None 이면 call_light 가 CHESS_ENGINE_URL 로 만든다. 시험에서 가짜 엔진으로 바꿔 끼운다."""
    return None


def _prepare(username: str) -> tuple[LightRequest, str | None] | JSONResponse:
    """유저명 검사 → Lichess → 지표 → 엔진 요청. 실패하면 에러 응답."""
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
    return build_light_request(metrics, speed), speed


def _engine_error(e: engine.EngineError) -> JSONResponse:
    if e.status == 503:
        return _error(503, "LLM_UNAVAILABLE", "코멘트 엔진을 지금 쓸 수 없습니다",
                      {"Retry-After": e.retry_after or DEFAULT_ENGINE_RETRY_AFTER})
    if e.status == 504:
        return _error(504, "LLM_TIMEOUT", "코멘트 엔진 응답 시간 초과")
    if 400 <= e.status < 500:
        logger.error("엔진이 요청을 거부함 (칩 계약 위반) status=%s error_code=%s message=%s",
                     e.status, e.error_code, e.message)
        return _error(500, "INTERNAL_ERROR", "코멘트 요청을 만드는 중 문제가 생겼습니다")
    return _error(502, "LLM_FORMAT", "코멘트 엔진이 코멘트를 만들지 못했습니다")


def to_screen(req: LightRequest, resp: dict, speed: str | None) -> dict:
    """엔진 응답 → 화면 응답. highlights 는 보낸 순서대로, key 로 짝짓는다 (엔진 순서를 믿지 않음)."""
    failed = set(resp.get("failed") or [])
    sentences: dict[str, str] = {}
    attempts = 0
    for it in resp.get("items") or []:
        if not isinstance(it, dict):
            continue
        attempts = max(attempts, int(it.get("attempts") or 0))
        if isinstance(it.get("key"), str) and isinstance(it.get("sentence"), str) and it["sentence"].strip():
            sentences[it["key"]] = it["sentence"]

    def sentence(item: Item) -> str:
        if item.key in failed or item.key not in sentences:
            return fallback_sentence(item)
        return sentences[item.key]

    summary = resp.get("summary")
    return {
        "summary": summary if isinstance(summary, str) and summary.strip() else FALLBACK_SUMMARY,
        "highlights": [{"key": i.key, "label": i.label, "value_text": i.value_text, "sentence": sentence(i)}
                       for i in req.items],
        "speed": speed,
        "attempt_count": attempts,
        "source": SOURCE,
    }


@app.get("/chess/api/health")
def health():
    return {"status": "ok"}


@app.get("/chess/api/engine-request/{username}")
def engine_request(username: str):
    prepared = _prepare(username)
    if isinstance(prepared, JSONResponse):
        return prepared
    req, _ = prepared
    return req.model_dump(mode="json", exclude_none=True)


@app.get("/chess/api/comment/{username}")
def comment(username: str):
    prepared = _prepare(username)
    if isinstance(prepared, JSONResponse):
        return prepared
    req, speed = prepared
    try:
        resp = engine.call_light(req, client=_engine_client())
    except engine.EngineError as e:
        return _engine_error(e)
    # checks·versions 는 화면에 내지 않고 로그로만 (QA 가 로그로 봄)
    logger.info("engine checks=%s versions=%s failed=%s", resp.get("checks"), resp.get("versions"), resp.get("failed"))
    return to_screen(req, resp, speed)

"""엔진 호출 함수. GET /chess/api/comment/{username} 이 부른다 (2일차).

계약: POST {CHESS_ENGINE_URL}/v1/comments/light
에러 ({error_code, message}): 400 INVALID_PAYLOAD · 502 LLM_FORMAT · 503 LLM_UNAVAILABLE(+Retry-After) · 504 LLM_TIMEOUT
"""
import os
from dataclasses import dataclass

import httpx

from app.contract import LightRequest

ENGINE_URL = os.getenv("CHESS_ENGINE_URL", "http://localhost:7001")


@dataclass
class EngineError(Exception):
    status: int
    error_code: str
    message: str
    retry_after: str | None = None


def call_light(req: LightRequest, client: httpx.Client | None = None) -> dict:
    """엔진 응답 {summary, items[{key, sentence, attempts}], failed[], checks, versions} 을 그대로 돌려준다.
    failed[] 의 key 는 호출하는 쪽이 칩 대체 문장(items[].direction)으로 채운다."""
    own = client is None
    # 엔진이 deadline_ms 안에 답하므로 HTTP 타임아웃은 그보다 조금 길게
    client = client or httpx.Client(base_url=ENGINE_URL, timeout=req.deadline_ms / 1000 + 2)
    try:
        r = client.post("/v1/comments/light", json=req.model_dump(mode="json", exclude_none=True))
    except httpx.TimeoutException as e:
        raise EngineError(504, "LLM_TIMEOUT", "엔진 응답 시간 초과") from e
    except httpx.HTTPError as e:
        raise EngineError(503, "LLM_UNAVAILABLE", f"엔진 연결 실패: {type(e).__name__}") from e
    finally:
        if own:
            client.close()
    if r.status_code == 200:
        try:
            return r.json()
        except ValueError as e:
            raise EngineError(502, "LLM_FORMAT", "엔진 응답이 JSON 이 아닙니다") from e
    try:
        body = r.json()
    except ValueError:
        body = {}
    raise EngineError(r.status_code, body.get("error_code", "UNKNOWN"), body.get("message", ""),
                      r.headers.get("Retry-After"))

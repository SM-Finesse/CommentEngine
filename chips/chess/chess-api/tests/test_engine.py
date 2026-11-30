"""엔진 호출 함수 — 가짜 엔진으로만 (실제 호출은 2일차)."""
import httpx
import pytest

from app.engine import EngineError, call_light
from app.items import build_light_request
from app.lichess import parse_user
from app.metrics import compute


@pytest.fixture
def req(user_json):
    m, s = compute(parse_user(user_json))
    return build_light_request(m, s)


def _client(handler):
    return httpx.Client(base_url="http://engine.test", transport=httpx.MockTransport(handler))


def test_200이면_응답_그대로(req):
    seen = {}

    def handler(r: httpx.Request):
        seen["path"] = r.url.path
        seen["body"] = r.read()
        return httpx.Response(200, json={"summary": "s", "items": [], "failed": ["chess_rating"],
                                         "checks": {}, "versions": {"engine": "e", "prompt": "p", "model": "m"}})

    out = call_light(req, _client(handler))
    assert seen["path"] == "/v1/comments/light"
    assert b'"deadline_ms"' in seen["body"] and b"deadlineMs" not in seen["body"]
    assert out["failed"] == ["chess_rating"]


@pytest.mark.parametrize("status, code, retry", [
    (400, "INVALID_PAYLOAD", None), (502, "LLM_FORMAT", None),
    (503, "LLM_UNAVAILABLE", "3"), (504, "LLM_TIMEOUT", None),
])
def test_계약_에러(req, status, code, retry):
    headers = {"Retry-After": retry} if retry else {}

    def handler(r):
        return httpx.Response(status, json={"error_code": code, "message": "m"}, headers=headers)

    with pytest.raises(EngineError) as e:
        call_light(req, _client(handler))
    assert (e.value.status, e.value.error_code, e.value.retry_after) == (status, code, retry)

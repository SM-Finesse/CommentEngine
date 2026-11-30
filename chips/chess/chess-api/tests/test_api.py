"""서비스 경로 — Lichess 는 가짜로 바꿔 끼운다."""
import pytest
from fastapi.testclient import TestClient

import app.main as main_module
from app import lichess
from app.lichess import parse_user

client = TestClient(main_module.app)


def test_health():
    assert client.get("/chess/api/health").json() == {"status": "ok"}


def test_엔진_요청_JSON(monkeypatch, user_json):
    monkeypatch.setattr(lichess, "fetch_user", lambda name: parse_user(user_json))
    r = client.get("/chess/api/engine-request/SamplePlayer")
    assert r.status_code == 200
    j = r.json()
    assert len(j["items"]) == 4 and j["context"]["name"] == "체스 전적 요약 첫 화면"
    assert "SamplePlayer" not in r.text


@pytest.mark.parametrize("exc, status, code", [
    (lichess.UserNotFound("x"), 404, "USER_NOT_FOUND"),
    (lichess.RateLimited("x"), 503, "SOURCE_RATE_LIMITED"),
    (lichess.LichessUnavailable("x"), 502, "SOURCE_UNAVAILABLE"),
])
def test_데이터_받기_실패(monkeypatch, exc, status, code):
    def boom(name):
        raise exc

    monkeypatch.setattr(lichess, "fetch_user", boom)
    r = client.get("/chess/api/engine-request/someone")
    assert r.status_code == status and r.json()["error_code"] == code
    if status == 503:
        assert r.headers["Retry-After"] == "60"


def test_대국이_없으면_422(monkeypatch):
    monkeypatch.setattr(lichess, "fetch_user", lambda name: lichess.UserStats(0, 0, 0, {}))
    r = client.get("/chess/api/engine-request/newbie")
    assert r.status_code == 422 and r.json()["error_code"] == "NO_METRICS"


@pytest.mark.parametrize("name", ["a", "bad name", "x" * 31, "한글"])
def test_유저명_형식이_아니면_400(name):
    r = client.get(f"/chess/api/engine-request/{name}")
    assert r.status_code == 400 and r.json()["error_code"] == "INVALID_USERNAME"

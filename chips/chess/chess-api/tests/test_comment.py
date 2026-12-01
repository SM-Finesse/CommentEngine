"""GET /chess/api/comment/{username} — 가짜 엔진(httpx.MockTransport) + 가짜 Lichess(monkeypatch).
2일차 지침 2.4 표의 10개 시험 + 엔진이 죽어도 engine-request 는 200."""
import json

import httpx
import pytest
from fastapi.testclient import TestClient

import app.main as main_module
from app import lichess
from app.lichess import parse_user

client = TestClient(main_module.app)
KEYS = ["chess_win_rate", "chess_draw_rate", "chess_rating", "chess_rating_trend"]


def _ok(items=None, failed=None, summary="엔진 요약입니다 (48.9%)"):
    if items is None:
        items = [{"key": k, "sentence": f"엔진 문장 {k}", "attempts": 1} for k in reversed(KEYS)]   # 일부러 순서를 뒤집음
    return {"summary": summary, "items": items, "failed": failed or [],
            "checks": {"number_match": 0}, "versions": {"engine": "e", "prompt": "p", "model": "m"}}


@pytest.fixture
def lichess_ok(monkeypatch, user_json):
    calls = []

    def fake(name):
        calls.append(name)
        return parse_user(user_json)

    monkeypatch.setattr(lichess, "fetch_user", fake)
    return calls


@pytest.fixture
def fake_engine(monkeypatch):
    """handler 를 바꿔 끼우는 가짜 엔진. seen 에 받은 요청이 쌓인다."""
    state = {"handler": lambda r: httpx.Response(200, json=_ok()), "seen": []}

    def handler(r: httpx.Request):
        state["seen"].append(r)
        return state["handler"](r)

    monkeypatch.setattr(main_module, "_engine_client",
                        lambda: httpx.Client(base_url="http://engine.test", transport=httpx.MockTransport(handler)))
    return state


# 1
def test_정상(lichess_ok, fake_engine):
    r = client.get("/chess/api/comment/SamplePlayer")
    assert r.status_code == 200
    j = r.json()
    assert [h["key"] for h in j["highlights"]] == KEYS                       # 보낸 순서 (엔진 순서 아님)
    assert all(h["sentence"] == f"엔진 문장 {h['key']}" for h in j["highlights"])
    assert j["summary"] == "엔진 요약입니다 (48.9%)"
    assert j["highlights"][0] == {"key": "chess_win_rate", "label": "승률", "value_text": "48.9%",
                                  "sentence": "엔진 문장 chess_win_rate"}
    assert j["speed"] == "blitz" and j["source"] == "Lichess" and j["attempt_count"] == 1
    assert "checks" not in j and "versions" not in j                          # 로그로만
    assert fake_engine["seen"][0].url.path == "/v1/comments/light"


# 2
def test_failed_항목만_대체_문장(lichess_ok, fake_engine):
    items = [{"key": k, "sentence": f"엔진 문장 {k}", "attempts": 2} for k in KEYS if k != "chess_draw_rate"]
    fake_engine["handler"] = lambda r: httpx.Response(200, json=_ok(items=items, failed=["chess_draw_rate"]))
    h = {x["key"]: x["sentence"] for x in client.get("/chess/api/comment/SamplePlayer").json()["highlights"]}
    assert h["chess_draw_rate"] == "비기는 대국이 종종 있는 편입니다 (6.0%)."
    assert h["chess_win_rate"] == "엔진 문장 chess_win_rate"


def test_items에_없는_항목도_대체_문장(lichess_ok, fake_engine):
    items = [{"key": "chess_win_rate", "sentence": "엔진 문장", "attempts": 1}]
    fake_engine["handler"] = lambda r: httpx.Response(200, json=_ok(items=items))
    h = {x["key"]: x["sentence"] for x in client.get("/chess/api/comment/SamplePlayer").json()["highlights"]}
    assert h["chess_win_rate"] == "엔진 문장"
    assert h["chess_rating"].endswith("(1,742).")


# 3
@pytest.mark.parametrize("summary", [None, "", "   "])
def test_엔진_요약이_없으면_대체_요약(lichess_ok, fake_engine, summary):
    fake_engine["handler"] = lambda r: httpx.Response(200, json=_ok(summary=summary))
    assert client.get("/chess/api/comment/SamplePlayer").json()["summary"] == main_module.FALLBACK_SUMMARY


def test_대체_요약에_숫자_없음():
    assert not any(c.isdigit() for c in main_module.FALLBACK_SUMMARY)


# 4
def test_엔진이_받은_몸통(lichess_ok, fake_engine, user_json):
    client.get("/chess/api/comment/SamplePlayer")
    body = fake_engine["seen"][0].read().decode("utf-8")
    sent = json.loads(body)
    assert len(sent["items"]) == 4
    for ident in (user_json["username"], user_json["id"], user_json["url"]):
        assert ident not in body


# 5
def test_엔진_503은_Retry_After_그대로(lichess_ok, fake_engine):
    fake_engine["handler"] = lambda r: httpx.Response(
        503, json={"error_code": "LLM_UNAVAILABLE", "message": "m"}, headers={"Retry-After": "30"})
    r = client.get("/chess/api/comment/SamplePlayer")
    assert r.status_code == 503 and r.json()["error_code"] == "LLM_UNAVAILABLE"
    assert r.headers["Retry-After"] == "30"
    assert len(fake_engine["seen"]) == 1                                       # 다시 부르지 않음


def test_엔진_503에_Retry_After가_없으면_5(lichess_ok, fake_engine):
    fake_engine["handler"] = lambda r: httpx.Response(503, json={"error_code": "LLM_UNAVAILABLE", "message": "m"})
    assert client.get("/chess/api/comment/SamplePlayer").headers["Retry-After"] == "5"


# 6
@pytest.mark.parametrize("status, code, expect_status, expect_code", [
    (504, "LLM_TIMEOUT", 504, "LLM_TIMEOUT"),
    (502, "LLM_FORMAT", 502, "LLM_FORMAT"),
    (500, "WHATEVER", 502, "LLM_FORMAT"),                                       # 그 밖 5xx
    (400, "INVALID_PAYLOAD", 500, "INTERNAL_ERROR"),
])
def test_엔진_에러_변환(lichess_ok, fake_engine, status, code, expect_status, expect_code):
    fake_engine["handler"] = lambda r: httpx.Response(status, json={"error_code": code, "message": "m"})
    r = client.get("/chess/api/comment/SamplePlayer")
    assert r.status_code == expect_status and r.json()["error_code"] == expect_code
    assert len(fake_engine["seen"]) == 1


def test_엔진_400은_로그_error(lichess_ok, fake_engine, caplog):
    fake_engine["handler"] = lambda r: httpx.Response(400, json={"error_code": "INVALID_PAYLOAD", "message": "dup"})
    with caplog.at_level("ERROR", logger="chess-api"):
        r = client.get("/chess/api/comment/SamplePlayer")
    assert "INVALID_PAYLOAD" not in r.text                                      # 화면에 그대로 내지 않음
    assert any("INVALID_PAYLOAD" in rec.getMessage() for rec in caplog.records)


def test_엔진_200인데_JSON이_아니면_502(lichess_ok, fake_engine):
    fake_engine["handler"] = lambda r: httpx.Response(200, text="<html>")
    r = client.get("/chess/api/comment/SamplePlayer")
    assert r.status_code == 502 and r.json()["error_code"] == "LLM_FORMAT"


# 7
def test_엔진_연결_안_됨(lichess_ok, fake_engine):
    def refuse(r):
        raise httpx.ConnectError("refused", request=r)

    fake_engine["handler"] = refuse
    r = client.get("/chess/api/comment/SamplePlayer")
    assert r.status_code == 503 and r.json()["error_code"] == "LLM_UNAVAILABLE"
    assert r.headers["Retry-After"] == "5"


def test_엔진이_죽어도_engine_request는_200(lichess_ok, fake_engine):
    def refuse(r):
        raise httpx.ConnectError("refused", request=r)

    fake_engine["handler"] = refuse
    assert client.get("/chess/api/engine-request/SamplePlayer").status_code == 200
    assert fake_engine["seen"] == []


# 8
def test_Lichess_404면_엔진_0회(monkeypatch, fake_engine):
    def boom(name):
        raise lichess.UserNotFound("유저를 찾을 수 없습니다")

    monkeypatch.setattr(lichess, "fetch_user", boom)
    r = client.get("/chess/api/comment/nobody")
    assert r.status_code == 404 and r.json()["error_code"] == "USER_NOT_FOUND"
    assert fake_engine["seen"] == []


# 9
def test_지표_0개면_422_엔진_0회(monkeypatch, fake_engine):
    monkeypatch.setattr(lichess, "fetch_user", lambda name: lichess.UserStats(0, 0, 0, {}))
    r = client.get("/chess/api/comment/newbie")
    assert r.status_code == 422 and r.json()["error_code"] == "NO_METRICS"
    assert fake_engine["seen"] == []


# 10
def test_attempt_count는_가장_큰_값(lichess_ok, fake_engine):
    items = [{"key": k, "sentence": "s", "attempts": a} for k, a in zip(KEYS[:3], [1, 3, 2])]
    fake_engine["handler"] = lambda r: httpx.Response(200, json=_ok(items=items))
    assert client.get("/chess/api/comment/SamplePlayer").json()["attempt_count"] == 3


def test_checks_versions는_로그로(lichess_ok, fake_engine, caplog):
    with caplog.at_level("INFO", logger="chess-api"):
        client.get("/chess/api/comment/SamplePlayer")
    msg = " ".join(rec.getMessage() for rec in caplog.records)
    assert "number_match" in msg and "versions" in msg

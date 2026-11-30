"""데이터 받기 — 가짜 응답(httpx.MockTransport)으로만. 실제 Lichess 는 부르지 않는다."""
import httpx
import pytest

from app import lichess


def _client(handler) -> httpx.Client:
    return httpx.Client(base_url="https://lichess.test", transport=httpx.MockTransport(handler))


def test_200_필요한_칸만_꺼냄(user_json):
    seen = {}

    def handler(req: httpx.Request):
        seen["path"], seen["query"] = req.url.path, dict(req.url.params)
        return httpx.Response(200, json=user_json)

    s = lichess.fetch_user("SamplePlayer", _client(handler))
    assert seen["path"] == "/api/user/SamplePlayer" and seen["query"] == {"profile": "false"}
    assert (s.win, s.loss, s.draw) == (520, 480, 64)
    assert set(s.perfs) == {"bullet", "blitz", "rapid", "classical"}     # puzzle·chess960 제외
    assert s.perfs["classical"].prov is True and s.perfs["blitz"].prov is False
    assert not hasattr(s, "username") and "SamplePlayer" not in repr(s)  # 개인 식별자를 들고 나가지 않음


def test_404는_UserNotFound():
    with pytest.raises(lichess.UserNotFound):
        lichess.fetch_user("nobody", _client(lambda r: httpx.Response(404)))


def test_닫힌_계정은_UserNotFound():
    body = {"id": "x", "username": "x", "disabled": True}
    with pytest.raises(lichess.UserNotFound):
        lichess.fetch_user("x", _client(lambda r: httpx.Response(200, json=body)))


def test_429는_RateLimited():
    with pytest.raises(lichess.RateLimited):
        lichess.fetch_user("x", _client(lambda r: httpx.Response(429)))


@pytest.mark.parametrize("status", [500, 502, 503])
def test_5xx는_Unavailable(status):
    with pytest.raises(lichess.LichessUnavailable):
        lichess.fetch_user("x", _client(lambda r: httpx.Response(status)))


def test_타임아웃은_Unavailable():
    def handler(req):
        raise httpx.ReadTimeout("slow", request=req)

    with pytest.raises(lichess.LichessUnavailable, match="시간 초과"):
        lichess.fetch_user("x", _client(handler))


def test_연결_실패는_Unavailable():
    def handler(req):
        raise httpx.ConnectError("refused", request=req)

    with pytest.raises(lichess.LichessUnavailable):
        lichess.fetch_user("x", _client(handler))


def test_JSON이_아니면_Unavailable():
    with pytest.raises(lichess.LichessUnavailable):
        lichess.fetch_user("x", _client(lambda r: httpx.Response(200, text="<html>")))


def test_count가_없으면_Unavailable(user_json):
    del user_json["count"]
    with pytest.raises(lichess.LichessUnavailable, match="형식"):
        lichess.fetch_user("x", _client(lambda r: httpx.Response(200, json=user_json)))


def test_기본_타임아웃은_짧게():
    assert lichess.TIMEOUT_SEC <= 5

"""지표 계산 (A안 4개) — 계산식·degree·reliability."""
import pytest

from app.contract import Degree
from app.lichess import Perf, UserStats, parse_user
from app.metrics import compute, degree, main_speed


def _stats(win=0, loss=0, draw=0, **perfs) -> UserStats:
    return UserStats(win=win, loss=loss, draw=draw, perfs=perfs)


def _p(games, rating=1500, prog=0, prov=False) -> Perf:
    return Perf(games=games, rating=rating, rd=50, prog=prog, prov=prov)


def test_샘플_전체(user_json):
    metrics, speed = compute(parse_user(user_json))
    assert speed == "blitz"                                   # chess960(2000판)·puzzle 은 후보가 아님
    got = {m.key: (m.value, m.reliability) for m in metrics}
    assert got == {
        "chess_win_rate": (48.9, "sufficient"),               # 520 / (520+480+64) — count.all(1080) 이 아님
        "chess_draw_rate": (6.0, "sufficient"),               # 64 / 1064
        "chess_rating": (1742.0, "sufficient"),
        "chess_rating_trend": (23.0, "sufficient"),
    }


def test_승률_분모는_결과가_난_대국():
    m, _ = compute(_stats(win=3, loss=1, draw=0))
    assert {x.key: x.value for x in m}["chess_win_rate"] == 75.0


def test_주력_시간_제한_동률이면_앞쪽():
    assert main_speed(_stats(bullet=_p(10), blitz=_p(10))) == "bullet"
    assert main_speed(_stats(rapid=_p(5), classical=_p(9))) == "classical"


def test_대국이_없으면_지표_없음():
    metrics, speed = compute(_stats(blitz=_p(0)))
    assert metrics == [] and speed is None


@pytest.mark.parametrize("key, value, expected", [
    ("chess_win_rate", 50.0, Degree.zero),
    ("chess_win_rate", 50.9, Degree.weak),
    ("chess_win_rate", 51.0, Degree.mid),
    ("chess_win_rate", 45.1, Degree.mid),
    ("chess_win_rate", 45.0, Degree.strong),
    ("chess_draw_rate", 0.0, Degree.zero),
    ("chess_draw_rate", 2.9, Degree.weak),
    ("chess_draw_rate", 10.0, Degree.strong),
    ("chess_rating", 1500, Degree.zero),
    ("chess_rating", 1599, Degree.weak),
    ("chess_rating", 1300, Degree.mid),
    ("chess_rating", 1800, Degree.strong),
    ("chess_rating_trend", 0, Degree.zero),
    ("chess_rating_trend", -9, Degree.weak),
    ("chess_rating_trend", 10, Degree.mid),
    ("chess_rating_trend", -30, Degree.strong),
])
def test_degree_경계(key, value, expected):
    assert degree(key, value) == expected


def test_결과가_적으면_insufficient():
    m, _ = compute(_stats(win=10, loss=5, draw=4))           # 19판 < 20
    assert {x.key: x.reliability for x in m}["chess_win_rate"] == "insufficient"


def test_잠정_레이팅이면_insufficient():
    m, _ = compute(_stats(blitz=_p(500, prov=True)))
    rel = {x.key: x.reliability for x in m}
    assert rel == {"chess_rating": "insufficient", "chess_rating_trend": "insufficient"}


def test_12판_미만이면_insufficient():
    m, _ = compute(_stats(blitz=_p(11)))
    assert all(x.reliability == "insufficient" for x in m)
    m, _ = compute(_stats(blitz=_p(12)))
    assert all(x.reliability == "sufficient" for x in m)

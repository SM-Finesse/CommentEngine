"""items[] / 엔진 요청 JSON 이 엔진 계약(api 모듈) 규칙에 맞는지."""
import json
import re

import pytest
from pydantic import ValidationError

from app.contract import Degree, Item, LightRequest
from app.items import build_light_request, fallback_sentence, to_item, value_text
from app.lichess import parse_user
from app.metrics import Metric, compute

ITEM_KEYS = {"key", "label", "meaning", "value_text", "direction", "degree", "reliability", "rules", "must_not"}


@pytest.fixture
def request_json(user_json) -> dict:
    metrics, speed = compute(parse_user(user_json))
    return build_light_request(metrics, speed).model_dump(mode="json", exclude_none=True)


def test_최상위_칸은_계약대로(request_json):
    assert set(request_json) == {"context", "items", "deadline_ms"}
    assert 1000 <= request_json["deadline_ms"] <= 120000
    assert 1 <= len(request_json["items"]) <= 32


def test_items_칸은_snake_case_계약대로(request_json):
    for it in request_json["items"]:
        assert set(it) == ITEM_KEYS
        assert it["degree"] in {"strong", "weak", "mid", "zero"}
        for k in ("key", "label", "meaning", "value_text", "direction", "reliability"):
            assert it[k].strip()                                   # @NotBlank


def test_key_중복_없음(request_json):
    keys = [it["key"] for it in request_json["items"]]
    assert len(keys) == len(set(keys))


def test_value_text는_화면_숫자_그대로(request_json):
    vt = {it["key"]: it["value_text"] for it in request_json["items"]}
    assert vt == {"chess_win_rate": "48.9%", "chess_draw_rate": "6.0%",
                  "chess_rating": "1,742", "chess_rating_trend": "+23"}


def test_개인_식별자가_없음(request_json, user_json):
    text = json.dumps(request_json, ensure_ascii=False)
    for ident in (user_json["username"], user_json["id"], user_json["url"]):
        assert ident not in text


@pytest.mark.parametrize("v, expected", [(23, "+23"), (-8, "-8"), (0, "0")])
def test_변화량_부호(v, expected):
    assert value_text(Metric("chess_rating_trend", float(v), "sufficient")) == expected


def test_direction_샘플(request_json):
    d = {it["key"]: (it["degree"], it["direction"]) for it in request_json["items"]}
    assert d["chess_win_rate"] == ("mid", "지는 대국이 이기는 대국보다 많은 편입니다")          # 48.9%
    assert d["chess_draw_rate"] == ("mid", "비기는 대국이 종종 있는 편입니다")                 # 6.0%
    assert d["chess_rating"] == ("mid", "블리츠 레이팅이 시작 레이팅보다 높은 편입니다")       # 1742
    assert d["chess_rating_trend"] == ("mid", "최근 블리츠 레이팅이 오른 편입니다")           # +23


# 모든 지표 × 모든 degree × 양쪽 방향
CASES = [
    ("chess_win_rate", v) for v in (50.0, 50.5, 49.5, 53.0, 47.0, 69.0, 31.0)
] + [
    ("chess_draw_rate", v) for v in (0.0, 1.0, 5.0, 12.0)
] + [
    ("chess_rating", v) for v in (1500.0, 1550.0, 1450.0, 1700.0, 1300.0, 2500.0, 900.0)
] + [
    ("chess_rating_trend", v) for v in (0.0, 5.0, -5.0, 20.0, -20.0, 40.0, -40.0)
]
SPEEDS = ["bullet", "blitz", "rapid", "classical", None]


@pytest.mark.parametrize("key, v", CASES)
@pytest.mark.parametrize("speed", SPEEDS)
def test_direction에_숫자_영어_없음(key, v, speed):
    d = to_item(Metric(key, v, "sufficient"), speed).direction
    assert not re.search(r"[0-9A-Za-z]", d), d
    assert not d.endswith(".")


@pytest.mark.parametrize("key, v", CASES)
def test_direction_세기는_degree와_맞음(key, v):
    it = to_item(Metric(key, v, "sufficient"), "blitz")
    d = it.direction
    if it.degree == Degree.strong:
        assert "뚜렷" in d
    elif it.degree == Degree.weak:
        assert "작" in d or "드문" in d
    elif it.degree == Degree.zero:
        assert "같은 수준" in d or "없습니다" in d
    else:                                             # mid = 방향만
        assert "편입니다" in d and "뚜렷" not in d and "작습니다" not in d


@pytest.mark.parametrize("key, up, down", [
    ("chess_win_rate", 60.0, 40.0), ("chess_rating", 1800.0, 1200.0), ("chess_rating_trend", 40.0, -40.0),
])
def test_direction_방향은_부호대로(key, up, down):
    a = to_item(Metric(key, up, "sufficient"), "blitz").direction
    b = to_item(Metric(key, down, "sufficient"), "blitz").direction
    assert a != b


def test_meaning에도_숫자_없음(request_json):
    for it in request_json["items"]:
        assert not re.search(r"[0-9]", it["meaning"]), it["meaning"]


def test_대체_문장은_숫자가_끝_괄호_안에만(request_json):
    for raw in request_json["items"]:
        s = fallback_sentence(Item(**raw))
        assert s.endswith(f"({raw['value_text']}).")
        body = s[: s.rindex("(")]
        assert not re.search(r"[0-9]", body), s


# ── 계약 모델 자체 (api 모듈 ContractTest 와 같은 범위) ──

def _item(key="a") -> Item:
    return to_item(Metric("chess_rating", 1600.0, "sufficient"), "blitz").model_copy(update={"key": key})


@pytest.mark.parametrize("deadline", [999, 120001])
def test_deadline_범위_밖은_거부(deadline):
    with pytest.raises(ValidationError):
        LightRequest(items=[_item()], deadline_ms=deadline)


@pytest.mark.parametrize("deadline", [1000, 120000])
def test_deadline_경계는_허용(deadline):
    LightRequest(items=[_item()], deadline_ms=deadline)


def test_항목_0개와_33개는_거부():
    with pytest.raises(ValidationError):
        LightRequest(items=[], deadline_ms=5000)
    with pytest.raises(ValidationError):
        LightRequest(items=[_item(f"k{i}") for i in range(33)], deadline_ms=5000)
    LightRequest(items=[_item(f"k{i}") for i in range(32)], deadline_ms=5000)


def test_key_중복은_거부():
    with pytest.raises(ValidationError, match="중복"):
        LightRequest(items=[_item("a"), _item("a")], deadline_ms=5000)


@pytest.mark.parametrize("field", ["key", "label", "meaning", "value_text", "direction", "reliability"])
@pytest.mark.parametrize("bad", ["", "   "])
def test_필수_칸_공백_거부(field, bad):
    data = _item().model_dump()
    data[field] = bad
    with pytest.raises(ValidationError):
        Item(**data)


def test_degree는_4칸_중_하나():
    data = _item().model_dump()
    data["degree"] = "high"
    with pytest.raises(ValidationError):
        Item(**data)


def test_모르는_칸은_거부():
    data = _item().model_dump()
    data["username"] = "someone"
    with pytest.raises(ValidationError):
        Item(**data)

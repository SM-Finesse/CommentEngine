"""지표 → 엔진 계약 items[] / 엔진 요청 JSON.

- value_text: 화면에 보일 숫자 문자열 그대로 (예: "54.2%", "1,742", "+23")
- direction: 한국어 방향 문장, 마침표 없음. 숫자·영어 금지. 문장 세기는 degree 와 맞춘다 (11/30 박덕현 회신)
    strong = 뚜렷 / mid = 방향만 / weak = 차이 작음 / zero = 같은 수준 (값이 기준점과 같을 때만)
- 엔진이 실패한 항목(failed[])은 칩 대체 문장 = direction + " (value_text)." — 숫자는 문장 끝 괄호 안에만 (엔진 NUMBER 검사)
- 유저명 등 개인 식별자는 넣지 않는다 (context.name 에도)
"""
from app.contract import EngineContext, Item, LightRequest
from app.contract import Degree
from app.metrics import Metric, degree

SPEED_KO = {"bullet": "불릿", "blitz": "블리츠", "rapid": "래피드", "classical": "클래식"}

LABELS = {
    "chess_win_rate": ("승률", "결과가 난 전체 대국 중 이긴 비율"),
    "chess_draw_rate": ("무승부 비율", "결과가 난 전체 대국 중 비긴 비율"),
    "chess_rating": ("레이팅", "가장 많이 둔 시간 제한의 현재 레이팅을 시작 레이팅과 견준 것"),
    "chess_rating_trend": ("최근 레이팅 변화", "가장 많이 둔 시간 제한에서 최근 대국들 동안의 레이팅 변화"),
}

CONTEXT = EngineContext(
    name="체스 전적 요약 첫 화면",
    rules=[
        "다른 유저와 비교하지 마세요('다른 유저', '평균적인 플레이어', '상위 몇 %').",
        "입력에 없는 숫자나 사실은 쓰지 마세요.",
        "공격적, 수비적 같은 플레이스타일은 쓰지 마세요. 입력은 전적 숫자뿐입니다.",
        "연승, 연패, 티어는 쓰지 마세요.",
    ],
)
COMMON_MUST_NOT = ["다른 유저", "다른 플레이어", "평균적인 플레이어", "상위", "연승", "연패", "티어", "공격적", "수비적"]
DEFAULT_DEADLINE_MS = 30000


def value_text(m: Metric) -> str:
    if m.key in ("chess_win_rate", "chess_draw_rate"):
        return f"{m.value:.1f}%"
    if m.key == "chess_rating":
        return f"{int(m.value):,}"
    v = int(m.value)                                   # chess_rating_trend
    return f"+{v}" if v > 0 else str(v)


# (기준점보다 클 때, 작을 때) 문장 — degree 별. zero 는 방향이 없으므로 한 문장
_WIN = {
    Degree.strong: ("이기는 대국이 지는 대국보다 뚜렷하게 많습니다", "지는 대국이 이기는 대국보다 뚜렷하게 많습니다"),
    Degree.mid: ("이기는 대국이 지는 대국보다 많은 편입니다", "지는 대국이 이기는 대국보다 많은 편입니다"),
    Degree.weak: ("이기는 대국이 지는 대국보다 조금 많지만 그 차이는 작습니다",
                  "지는 대국이 이기는 대국보다 조금 많지만 그 차이는 작습니다"),
}
_DRAW = {   # 무승부 비율은 기준점이 0이라 방향이 하나뿐
    Degree.strong: "비기는 대국이 뚜렷하게 많은 편입니다",
    Degree.mid: "비기는 대국이 종종 있는 편입니다",
    Degree.weak: "비기는 대국이 드문 편입니다",
    Degree.zero: "비긴 대국이 없습니다",
}


def direction(m: Metric, speed: str | None) -> str:
    deg = degree(m.key, m.value)
    if m.key == "chess_win_rate":
        if deg is Degree.zero:
            return "이기는 대국과 지는 대국이 같은 수준입니다"
        return _WIN[deg][0 if m.value > 50.0 else 1]
    if m.key == "chess_draw_rate":
        return _DRAW[deg]
    sp = SPEED_KO.get(speed or "", "주력 시간 제한")
    up = m.value > (1500 if m.key == "chess_rating" else 0)
    if m.key == "chess_rating":
        return {
            Degree.zero: f"{sp} 레이팅이 시작 레이팅과 같은 수준입니다",
            Degree.strong: f"{sp} 레이팅이 시작 레이팅보다 뚜렷하게 {'높습니다' if up else '낮습니다'}",
            Degree.mid: f"{sp} 레이팅이 시작 레이팅보다 {'높은' if up else '낮은'} 편입니다",
            Degree.weak: f"{sp} 레이팅이 시작 레이팅보다 조금 {'높지만' if up else '낮지만'} 그 차이는 작습니다",
        }[deg]
    return {                                           # chess_rating_trend
        Degree.zero: f"최근 {sp} 레이팅이 같은 수준입니다",
        Degree.strong: f"최근 {sp} 레이팅이 뚜렷하게 {'올랐습니다' if up else '내렸습니다'}",
        Degree.mid: f"최근 {sp} 레이팅이 {'오른' if up else '내린'} 편입니다",
        Degree.weak: f"최근 {sp} 레이팅이 조금 {'올랐지만' if up else '내렸지만'} 그 폭은 작습니다",
    }[deg]


def fallback_sentence(item: Item) -> str:
    """엔진 failed[] 항목에 칩이 대신 쓰는 문장. 숫자는 문장 끝 괄호 안에만."""
    return f"{item.direction} ({item.value_text})."


def to_item(m: Metric, speed: str | None) -> Item:
    label, meaning = LABELS[m.key]
    return Item(
        key=m.key,
        label=label,
        meaning=meaning,
        value_text=value_text(m),
        direction=direction(m, speed),
        degree=degree(m.key, m.value),
        reliability=m.reliability,
        rules=[],
        must_not=list(COMMON_MUST_NOT),
    )


def build_light_request(metrics: list[Metric], speed: str | None,
                        deadline_ms: int = DEFAULT_DEADLINE_MS) -> LightRequest:
    """엔진 POST /v1/comments/light 요청. 지표가 0개면 계약(items 1~32)에 어긋나 ValueError."""
    return LightRequest(context=CONTEXT, items=[to_item(m, speed) for m in metrics], deadline_ms=deadline_ms)

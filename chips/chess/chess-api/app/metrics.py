"""지표 계산 (A안: 전적 요약 4개). 근거와 기준표는 chips/chess/README.md.

degree 는 "기준점에서 얼마나 떨어졌나" — 반올림한 값이 기준점과 같으면 zero.
기준 숫자는 PM 확인 전 제안값이라 THRESHOLDS 한 곳에 모아 둔다.
reliability 는 "sufficient" / "insufficient" (계약 확인 질문 중 — 박덕현 회신 뒤 맞춤).
"""
from dataclasses import dataclass

from app.contract import Degree
from app.lichess import SPEEDS, Perf, UserStats

# key: (기준점, weak 상한, mid 상한)  — |값 - 기준점| < weak 상한 → weak, < mid 상한 → mid, 그 이상 → strong
THRESHOLDS: dict[str, tuple[float, float, float]] = {
    "chess_win_rate": (50.0, 1.0, 5.0),          # %, %p
    "chess_draw_rate": (0.0, 3.0, 10.0),         # %
    "chess_rating": (1500.0, 100.0, 300.0),      # Lichess 시작 레이팅 1500
    "chess_rating_trend": (0.0, 10.0, 30.0),     # 최근 약 11판 변화
}
MIN_RESULT_GAMES = 20     # 승률·무승부율: 결과가 난 대국이 이보다 적으면 insufficient (제안값)
MIN_PERF_GAMES = 12       # 레이팅·변화: prog 계산용 레이팅 기록 12개가 차려면 12판 (lila Perf.recentMaxSize)


@dataclass(frozen=True)
class Metric:
    key: str
    value: float          # 반올림한 값 (화면 표기와 같은 자릿수)
    reliability: str


def main_speed(stats: UserStats) -> str | None:
    """bullet·blitz·rapid·classical 중 대국 수가 가장 많은 것. 같으면 SPEEDS 순서가 앞인 것. 한 판도 없으면 None."""
    best = max(SPEEDS, key=lambda s: (stats.perfs[s].games if s in stats.perfs else -1, -SPEEDS.index(s)))
    if best not in stats.perfs or stats.perfs[best].games == 0:
        return None
    return best


def degree(key: str, value: float) -> Degree:
    base, weak_max, mid_max = THRESHOLDS[key]
    d = abs(value - base)
    if d == 0:
        return Degree.zero
    if d < weak_max:
        return Degree.weak
    if d < mid_max:
        return Degree.mid
    return Degree.strong


def _rel(ok: bool) -> str:
    return "sufficient" if ok else "insufficient"


def compute(stats: UserStats) -> tuple[list[Metric], str | None]:
    """지표 목록과 주력 시간 제한. 값을 만들 수 없는 지표는 뺀다 (대국이 0판 등)."""
    out: list[Metric] = []
    results = stats.win + stats.loss + stats.draw
    if results > 0:
        enough = results >= MIN_RESULT_GAMES
        out.append(Metric("chess_win_rate", round(stats.win / results * 100, 1), _rel(enough)))
        out.append(Metric("chess_draw_rate", round(stats.draw / results * 100, 1), _rel(enough)))
    speed = main_speed(stats)
    if speed is not None:
        p: Perf = stats.perfs[speed]
        enough = not p.prov and p.games >= MIN_PERF_GAMES
        out.append(Metric("chess_rating", float(p.rating), _rel(enough)))
        out.append(Metric("chess_rating_trend", float(p.prog), _rel(enough)))
    return out, speed

"""Lichess 공개 API 클라이언트 (키 없음).

GET https://lichess.org/api/user/{username}  — 명세: lichess-org/api doc/specs (UserExtended, Perf, Count)
- 타임아웃은 짧게 (기본 3초). 실패는 아래 예외 세 가지로만 나간다.
- 받은 응답에서 지표 계산에 필요한 칸만 꺼낸다. 유저명·id·url·profile 등은 들고 나가지 않는다.
"""
import os
from dataclasses import dataclass

import httpx

BASE_URL = os.getenv("CHESS_LICHESS_BASE_URL", "https://lichess.org")
TIMEOUT_SEC = float(os.getenv("CHESS_LICHESS_TIMEOUT_SEC", "3"))
USER_AGENT = "CommentEngine-chess-chip/0.1"   # Lichess 는 User-Agent 없는 요청을 막거나 제한할 수 있음

SPEEDS = ("bullet", "blitz", "rapid", "classical")   # 주력 시간 제한 후보 (변형·통신·퍼즐 제외)


class LichessError(Exception):
    """칩이 내보내는 데이터 받기 실패의 공통 부모."""


class UserNotFound(LichessError):
    """404 — 없는 유저이거나 닫힌 계정."""


class RateLimited(LichessError):
    """429 — 무인증 요청 제한."""


class LichessUnavailable(LichessError):
    """타임아웃·연결 실패·5xx·형식이 다른 응답."""


@dataclass(frozen=True)
class Perf:
    games: int
    rating: int
    rd: int
    prog: int
    prov: bool


@dataclass(frozen=True)
class UserStats:
    """지표 계산에 쓰는 값만. 개인 식별자는 담지 않는다."""
    win: int
    loss: int
    draw: int
    perfs: dict[str, Perf]   # SPEEDS 중 응답에 있는 것만


def parse_user(data: dict) -> UserStats:
    try:
        count = data["count"]
        perfs = {}
        for speed in SPEEDS:
            p = (data.get("perfs") or {}).get(speed)
            if p is None:
                continue
            perfs[speed] = Perf(games=int(p["games"]), rating=int(p["rating"]), rd=int(p["rd"]),
                                prog=int(p["prog"]), prov=bool(p.get("prov", False)))
        return UserStats(win=int(count["win"]), loss=int(count["loss"]), draw=int(count["draw"]), perfs=perfs)
    except (KeyError, TypeError, ValueError) as e:
        raise LichessUnavailable(f"Lichess 응답 형식이 다릅니다: {e!r}") from e


def fetch_user(username: str, client: httpx.Client | None = None) -> UserStats:
    own = client is None
    client = client or httpx.Client(base_url=BASE_URL, timeout=TIMEOUT_SEC, headers={"User-Agent": USER_AGENT})
    try:
        r = client.get(f"/api/user/{username}", params={"profile": "false"})
    except httpx.TimeoutException as e:
        raise LichessUnavailable("Lichess 응답 시간 초과") from e
    except httpx.HTTPError as e:
        raise LichessUnavailable(f"Lichess 연결 실패: {type(e).__name__}") from e
    finally:
        if own:
            client.close()
    if r.status_code == 404:
        raise UserNotFound("유저를 찾을 수 없습니다")
    if r.status_code == 429:
        raise RateLimited("Lichess 요청 제한에 걸렸습니다")
    if r.status_code != 200:
        raise LichessUnavailable(f"Lichess 응답 {r.status_code}")
    try:
        data = r.json()
    except ValueError as e:
        raise LichessUnavailable("Lichess 응답이 JSON 이 아닙니다") from e
    if data.get("disabled"):
        raise UserNotFound("닫힌 계정입니다")
    return parse_user(data)

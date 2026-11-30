import json
from pathlib import Path

import pytest

SAMPLES = Path(__file__).parent / "samples"


@pytest.fixture
def user_json() -> dict:
    """Lichess GET /api/user/{username} 가짜 응답 (공식 명세 UserExtended 모양, 숫자는 지어낸 값)."""
    return json.loads((SAMPLES / "user.json").read_text(encoding="utf-8"))

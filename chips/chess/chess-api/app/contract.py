"""엔진 계약 (api 모듈 com.commentengine.api) 을 Python 으로 옮긴 것.

원본: api/src/main/java/com/commentengine/api/{Item,LightRequest,EngineContext,Degree}.java
- 칸 이름은 JSON 그대로 snake_case
- @NotBlank → 빈 문자열·공백만 있는 문자열 금지
- deadline_ms 1,000~120,000 / items 1~32개
- items[].key 중복 금지 — Java DTO 에는 검사가 없지만 설계상 규칙이라 칩에서 막는다
"""
from enum import Enum

from pydantic import BaseModel, ConfigDict, Field, field_validator

NonBlank = Field(min_length=1, pattern=r"\S")


class Degree(str, Enum):
    strong = "strong"
    weak = "weak"
    mid = "mid"
    zero = "zero"


class _Strict(BaseModel):
    model_config = ConfigDict(extra="forbid")


class Item(_Strict):
    key: str = NonBlank
    label: str = NonBlank
    meaning: str = NonBlank
    value_text: str = NonBlank
    direction: str = NonBlank
    degree: Degree
    reliability: str = NonBlank
    rules: list[str] | None = None
    must_not: list[str] | None = None


class EngineContext(_Strict):
    name: str | None = None
    rules: list[str] | None = None


class LightRequest(_Strict):
    context: EngineContext | None = None
    items: list[Item] = Field(min_length=1, max_length=32)
    deadline_ms: int = Field(ge=1000, le=120000)

    @field_validator("items")
    @classmethod
    def _unique_keys(cls, v: list[Item]) -> list[Item]:
        keys = [i.key for i in v]
        if len(keys) != len(set(keys)):
            raise ValueError("items[].key 가 중복됩니다")
        return v

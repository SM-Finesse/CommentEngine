# Finesse Chess API 명세 (프론트 ↔ 백엔드)

| 항목 | 내용 |
|---|---|
| 상태 | **프론트 제안안** — 백엔드 구현하면서 바꿀 곳이 있으면 이 문서와 `frontend/src/api/types.ts`를 같이 고친다 |
| 프론트 | `frontend/` (React) — 이 명세대로 만들었고, `npm run dev:mock`이 이 모양의 가짜 응답을 준다 |
| 바탕 | Finesse(테트리스) 모놀리식 API 모양 + CommentEngine 체스 칩(`chips/chess`)의 지표 · 에러 코드 |

프론트는 같은 출처의 `/api/...`만 부른다 (개발: Vite 프록시 → `localhost:8080`, 운영: Nginx → `BACKEND_UPSTREAM`).
JSON 칸 이름은 **snake_case**.

---

## 1. `GET /api/v1/stats/{username}`

지표 화면에 필요한 값. 빠르게 돌려준다 (LLM을 부르지 않음). 화면은 이 응답으로 먼저 그려진다.

| 쿼리 | 뜻 |
|---|---|
| `refresh=true` | 캐시를 건너뛰고 Lichess를 다시 조회 ("전적 갱신" 버튼) |

```json
{
  "username": "ExamplePlayer",
  "title": null,
  "created_at": "2021-03-05T10:12:00Z",
  "seen_at": "2026-12-10T09:30:00Z",
  "count": { "all": 1342, "rated": 1288, "win": 690, "loss": 571, "draw": 81 },
  "perfs": [
    { "speed": "bullet", "rating": 1588, "rd": 71, "prog": -14, "games": 212, "provisional": false },
    { "speed": "blitz", "rating": 1742, "rd": 48, "prog": 23, "games": 903, "provisional": false }
  ],
  "main_speed": "blitz",
  "rating_history": [
    { "date": "2025-12-11", "rating": 1655 },
    { "date": "2026-12-10", "rating": 1742 }
  ],
  "cold_start": { "active": false, "games": 1342, "required": 20 },
  "fetched_at": "2026-12-10T09:40:00Z"
}
```

| 칸 | 뜻 | Lichess에서 |
|---|---|---|
| `username` | Lichess 표기 그대로 (대소문자). 프론트는 이 값을 최근 검색에 남긴다 | `username` |
| `title` | GM · IM · FM 등, 없으면 `null` | `title` |
| `created_at` · `seen_at` | 가입 · 마지막 접속 (ISO 8601) | `createdAt` · `seenAt` (밀리초) |
| `count.*` | 전체 · 레이팅 대국 · 승 · 패 · 무 | `count.all` · `rated` · `win` · `loss` · `draw` |
| `perfs[]` | `bullet` → `blitz` → `rapid` → `classical` 순서, **한 판이라도 둔 것만** | `perfs.<speed>` |
| `perfs[].prog` | 최근 약 12판 레이팅 변화 | `prog` |
| `perfs[].provisional` | 잠정 레이팅 (화면에 `?`) | `prov` (없으면 `false`) |
| `main_speed` | 위 4개 중 `games`가 가장 많은 것, 같으면 앞 순서. 한 판도 없으면 `null` | 칩 `metrics.main_speed()`와 같음 |
| `rating_history[]` | `main_speed`의 레이팅 기록, **오래된 것부터**, 최근 1년. 없으면 `[]` | `GET /api/user/{username}/rating-history` |
| `cold_start` | 결과가 난 대국(승+패+무)이 `required`보다 적으면 `active: true` → 프론트는 코멘트를 부르지 않는다 | `required` = 20 (칩 `MIN_RESULT_GAMES`) |
| `fetched_at` | 백엔드가 Lichess에서 받은 시각 (캐시면 예전 시각) | — |

> **rating-history 주의:** Lichess 응답의 점은 `[년, 월, 일, 레이팅]`이고 **월이 0부터** 시작한다 (`[2026, 0, 5, 1700]` = 2026-01-05). `date`로 바꿀 때 +1.

---

## 2. `GET /api/v1/comment/{username}?scope=light`

AI 코멘트. LLM이 문장을 만들어 **수십 초** 걸릴 수 있다 (프론트 Nginx 읽기 제한 120초). 프론트는 stats를 그린 뒤에, 콜드스타트가 아닐 때만 부른다.

```json
{
  "summary": "이번 분석에서 눈에 띄는 점은 …",
  "highlights": [
    { "key": "chess_win_rate", "label": "승률", "value_text": "51.4%", "sentence": "… (51.4%)" },
    { "key": "chess_draw_rate", "label": "무승부 비율", "value_text": "6.0%", "sentence": "…" },
    { "key": "chess_rating", "label": "레이팅", "value_text": "1,742", "sentence": "…" },
    { "key": "chess_rating_trend", "label": "최근 레이팅 변화", "value_text": "+23", "sentence": "…" }
  ],
  "speed": "blitz",
  "attempt_count": 1,
  "source": "Lichess"
}
```

- CommentEngine 체스 칩의 화면 응답(`chips/chess/README.md`)과 **같은 모양**이다.
- `highlights`는 화면에 보일 순서 그대로. 프론트는 다시 정렬하지 않는다.
- `value_text`는 화면에 그대로 찍힌다 → **stats와 같은 값**이어야 한다 (승률 = `win / (win+loss+draw)`, 소수 첫째 자리). Finesse에서 프론트가 숫자를 다시 계산했다가 AI 문장과 어긋난 적이 있어, 계산은 백엔드만 한다.
- 문장은 글자로만 그린다 (HTML로 해석하지 않음).

---

## 3. 에러

모든 에러 본문:

```json
{ "error_code": "USER_NOT_FOUND", "message": "사람이 읽는 설명 (화면에는 안 나옴)", "retry_after_seconds": 60 }
```

`retry_after_seconds`는 선택. 503이면 **`Retry-After` 헤더(초)** 를 주고, 프론트는 그동안 "다시 시도" 버튼을 잠근다 (자동 재시도 없음, 최대 60초). 헤더가 없으면 본문 값, 둘 다 없으면 5초.

| 상태 | `error_code` | 언제 | 화면 |
|---|---|---|---|
| 400 | `INVALID_USERNAME` | 닉네임 형식 (영문 · 숫자 · `_` · `-`, 2~30자) | 다시 시도 없이 "다른 닉네임 검색" |
| 404 | `USER_NOT_FOUND` | Lichess 404, 닫힌 계정 | 〃 |
| 422 | `NO_METRICS` | 대국 기록이 없어 지표를 못 만듦 | 〃 |
| 502 | `SOURCE_UNAVAILABLE` | Lichess 타임아웃 · 연결 실패 · 5xx · 형식 오류 | 다시 시도 |
| 503 | `SOURCE_RATE_LIMITED` | Lichess 429 (+ `Retry-After`) | N초 뒤 다시 시도 |
| 503 | `SERVER_BUSY` | 백엔드 동시 요청 한도 (+ `Retry-After`) | N초 뒤 다시 시도 |
| 503 | `LLM_UNAVAILABLE` | 생성 서버 없음 · 장애 (comment만, + `Retry-After`) | 코멘트 칸에서 N초 뒤 다시 시도 |
| 504 | `LLM_TIMEOUT` | 생성 시간 초과 (comment만) | 코멘트 칸에서 다시 시도 |
| 502 | `LLM_FORMAT` | 생성 결과를 못 씀 (comment만) | 코멘트 칸에서 다시 시도 |

- comment 에러는 **코멘트 칸에만** 보이고, 이미 그린 지표는 그대로 둔다.
- 모르는 코드 · JSON이 아닌 에러(프록시 502 HTML 등)는 "일시적인 오류가 발생했습니다"로 보인다.
- `message`는 화면에 쓰지 않는다 (내부 문구가 사용자에게 새지 않게).

---

## 4. 프론트가 정한 것 · 백엔드와 확인할 것

| # | 내용 |
|---|---|
| 1 | 콜드스타트 기준 20판 — 칩 제안값. 바꾸면 `required`만 바꾸면 되고 프론트는 그대로 |
| 2 | `rating_history` 기간(최근 1년) · 점 개수 상한 — 너무 많으면 백엔드에서 줄여도 된다 (프론트는 받은 점을 다 그림) |
| 3 | 헤비 뷰(`scope=heavy`, SSE 챕터)는 아직 없음 — 체스 챕터를 정하면 Finesse와 같은 방식(`event: chapter` ×N, `done`)으로 붙인다 |
| 4 | 캐시 시간 — 프론트는 `fetched_at`으로 "N분 전 받은 전적"만 보여 준다 |

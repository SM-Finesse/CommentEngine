# chess 칩 (조각 13)

Lichess 공개 데이터로 체스 전적 지표를 계산해 엔진 계약 `POST /v1/comments/light` 요청을 만드는 칩입니다.
목적은 "본체 코드를 한 줄도 안 고치고 칩만 꽂아도 코멘트가 나온다"는 증명입니다.
엔진 코드는 보지 않고 `api` 모듈(계약)만 보고 만들었습니다.

## 흐름

```
GET :8080/chess/api/comment/{username}
  gateway ─(chips/chess/gateway.yml)─▶ chess-api :8093 ─┬─▶ Lichess
                                                        └─▶ comment-engine :7001  POST /v1/comments/light
```

- 1일차: Lichess 데이터 받기 → 지표 계산 → 계약 `items[]` → 엔진 요청 JSON
- 2일차: 엔진 호출, 화면 응답(대체 문장·대체 요약), 엔진 에러 변환, `Dockerfile`·`gateway.yml`·`compose.yml`

## 폴더

```
chess-api/
  app/
    contract.py   엔진 계약을 pydantic으로 옮긴 것 (값 범위·key 중복 검사 포함)
    lichess.py    Lichess 클라이언트 (타임아웃 3초, 실패는 예외 3종)
    metrics.py    지표 계산·degree·reliability
    items.py      지표 → items[] / 엔진 요청 JSON
    engine.py     엔진 호출 함수
    main.py       FastAPI 서비스 (코멘트 경로, 화면 응답, 에러 변환)
  scripts/make_example.py   실제 Lichess로 요청 JSON 예시 만들기
  tests/
  Dockerfile      이미지에는 app/ 과 requirements.txt 만 (tests·scripts 제외)
gateway.yml       gateway에 /chess/api/** 경로를 꽂는 파일
compose.yml       본체 compose에 겹쳐 쓰는 칩 서비스
```

## 실행

```powershell
cd chips\chess\chess-api
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
python -m pytest -q
python -m uvicorn app.main:app --port 8093
```

| 경로 | 내용 |
|---|---|
| `GET /chess/api/health` | 상태 |
| `GET /chess/api/comment/{username}` | 코멘트 (Lichess → 지표 → 엔진 → 화면 응답) |
| `GET /chess/api/engine-request/{username}` | 엔진에 보낼 요청 JSON (엔진은 부르지 않음, QA용. 엔진이 죽어도 200) |

화면 응답 (`comment`):

```json
{
  "summary": "…",
  "highlights": [{"key": "chess_win_rate", "label": "승률", "value_text": "54.2%", "sentence": "…"}],
  "speed": "blitz",
  "attempt_count": 1,
  "source": "Lichess"
}
```

- `highlights`는 보낸 항목 순서대로 (엔진 순서를 믿지 않고 `key`로 짝지음)
- `sentence`: 엔진 문장. `failed[]`에 있거나 엔진 `items[]`에 없으면 칩 대체 문장 `방향 문장 (값).`
- `summary`: 엔진 요약. `null`이거나 비면 칩 대체 요약 `체스 전적에서 눈에 띄는 점을 정리했습니다.`
- `attempt_count`: 엔진 `items[].attempts` 중 가장 큰 값
- 엔진 응답의 `checks`, `versions`는 로그로만

테트리스 칩(`/api/**`)과 겹치지 않게 `/chess/api`로 시작합니다.

| 에러 (`{error_code, message}`) | 코드 |
|---|---|
| `INVALID_USERNAME` | 400 |
| `USER_NOT_FOUND` (Lichess 404·닫힌 계정) | 404 |
| `NO_METRICS` (대국 기록 없음) | 422 |
| `SOURCE_UNAVAILABLE` (타임아웃·연결 실패·5xx·형식 오류) | 502 |
| `SOURCE_RATE_LIMITED` (Lichess 429) | 503 + `Retry-After: 60` |
| `LLM_UNAVAILABLE` (엔진 503·연결 안 됨, `comment`만) | 503 + `Retry-After` (엔진 값, 없으면 5) |
| `LLM_TIMEOUT` (엔진 504) | 504 |
| `LLM_FORMAT` (엔진 502·그 밖 5xx) | 502 |
| `INTERNAL_ERROR` (엔진 400 등 4xx — 칩이 계약을 어긴 것, `logging.error`) | 500 |

엔진이 에러로 답한 것은 다시 부르지 않습니다 (엔진 안에서 이미 다시 시도함).

## 꽂기·빼기 (compose)

본체 compose에 `chips/chess/compose.yml`을 겹쳐 씁니다. `.env`는 고치지 않고 PowerShell 창에서만 꽂아 봅니다.

```powershell
$env:COMPOSE_FILE = "docker-compose.yml:chips/tetris/compose.yml:e2e/test-gen/compose.yml:chips/chess/compose.yml"
docker compose up -d --build --wait
curl.exe http://localhost:8080/chess/api/health
```

뽑기: `$env:COMPOSE_FILE = $null` → `docker compose up -d --remove-orphans`. 생성 서버 주소(`ENGINE_SERVERS`)는 이 칩이 주지 않습니다.

환경변수: `CHESS_LICHESS_TIMEOUT_SEC`(기본 3), `CHESS_LICHESS_BASE_URL`, `CHESS_ENGINE_URL`(기본 `http://localhost:7001`)

## 지표 (A안: 전적 요약)

원천: `GET https://lichess.org/api/user/{username}` (키 없음). 주력 시간 제한 = bullet·blitz·rapid·classical 중 대국 수가 가장 많은 것.

| key | label | 계산식 | value_text 예 | degree 기준 |
|---|---|---|---|---|
| `chess_win_rate` | 승률 | `count.win / (win+loss+draw)` | `54.2%` | 50%와 차이: strong ≥5%p · mid 1~5%p · weak <1%p · zero =50.0% |
| `chess_draw_rate` | 무승부 비율 | `count.draw / (win+loss+draw)` | `6.1%` | strong ≥10% · mid 3~10% · weak <3% · zero =0.0% |
| `chess_rating` | 레이팅 | `perfs.<주력>.rating` | `1,742` | 1500과 차이: strong ≥300 · mid 100~300 · weak <100 · zero =1500 |
| `chess_rating_trend` | 최근 레이팅 변화 | `perfs.<주력>.prog` | `+23` | 절댓값: strong ≥30 · mid 10~30 · weak <10 · zero =0 |

- 분모를 `count.all`로 하지 않는 이유: `count.all`은 결과 없이 끝난 대국도 셉니다 (lila `UserRepo.incNbGames`)
- `prog`: 최근 기록된 레이팅 최대 12개의 처음과 끝 차이 (lila `perf.scala`, `Perf.recentMaxSize = 12`)
- reliability: 승률·무승부율은 결과가 난 대국 20판 미만, 레이팅·변화는 `prov: true`(편차 110 초과) 또는 12판 미만이면 `insufficient`

## 개인 식별자

유저명은 Lichess 조회에만 쓰고, 받은 응답에서 지표 계산에 필요한 칸만 꺼냅니다. 엔진 요청 JSON에는 유저명·id·url이 들어가지 않습니다 (시험으로 확인).

## 계약에서 확인한 것 (11/30 박덕현 회신)

| 칸 | 규칙 |
|---|---|
| `direction` | 한국어 방향 문장. 숫자·영어 금지 (`"up"`은 계약 시험용 예시일 뿐) |
| `degree` | 문장 세기. strong = 뚜렷 / mid = 방향만 / weak = 차이 작음 / zero = 같은 수준(값이 기준점과 같을 때만). `direction` 문장 세기와 맞춤 |
| `reliability` | `sufficient` / `insufficient` 두 값만. `insufficient`면 엔진이 "기록이 적어" 단서를 붙임 |
| `items[].key` 중복 | 계약에 아직 없음. 엔진이 이번 주 400 `INVALID_PAYLOAD`로 막을 예정, 칩에서도 막음 |
| 숫자 위치 | 문장 끝 괄호 안에만 (엔진 NUMBER 검사). 칩 대체 문장도 `방향 문장 (값).` 모양 (`items.fallback_sentence`) |

분야는 A안(전적 요약)으로 확정. degree 기준 숫자는 `app/metrics.py`의 `THRESHOLDS` 한 곳만 바꾸면 됩니다.

데이터 출처: [Lichess](https://lichess.org) 공개 API

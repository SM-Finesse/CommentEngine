# chess 칩 (조각 13)

Lichess 공개 데이터로 체스 전적 지표를 계산해 엔진 계약 `POST /v1/comments/light` 요청을 만드는 칩입니다.
목적은 "본체 코드를 한 줄도 안 고치고 칩만 꽂아도 코멘트가 나온다"는 증명입니다.
엔진 코드는 보지 않고 `api` 모듈(계약)만 보고 만들었습니다.

## 1일차 범위

- Lichess 데이터 받기 → 지표 계산 → 계약 `items[]` → 엔진 요청 JSON까지
- 엔진 호출 함수(`app/engine.py`)는 만들어만 두고 부르지 않습니다 (엔진 조각 5·7b 병합 뒤 2일차)
- `gateway.yml`, `compose.yml`, `Dockerfile`은 2일차

## 폴더

```
chess-api/
  app/
    contract.py   엔진 계약을 pydantic으로 옮긴 것 (값 범위·key 중복 검사 포함)
    lichess.py    Lichess 클라이언트 (타임아웃 3초, 실패는 예외 3종)
    metrics.py    지표 계산·degree·reliability
    items.py      지표 → items[] / 엔진 요청 JSON
    engine.py     엔진 호출 함수 (2일차에 연결)
    main.py       FastAPI 서비스
  scripts/make_example.py   실제 Lichess로 요청 JSON 예시 만들기
  tests/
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
| `GET /chess/api/engine-request/{username}` | 엔진 요청 JSON (엔진은 부르지 않음) |

테트리스 칩(`/api/**`)과 겹치지 않게 `/chess/api`로 시작합니다.

| 에러 (`{error_code, message}`) | 코드 |
|---|---|
| `INVALID_USERNAME` | 400 |
| `USER_NOT_FOUND` (Lichess 404·닫힌 계정) | 404 |
| `NO_METRICS` (대국 기록 없음) | 422 |
| `SOURCE_UNAVAILABLE` (타임아웃·연결 실패·5xx·형식 오류) | 502 |
| `SOURCE_RATE_LIMITED` (Lichess 429) | 503 + `Retry-After: 60` |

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

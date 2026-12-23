# chess 칩 (Java)

Lichess 공개 데이터로 체스 전적 지표를 계산하고, 엔진 계약 `POST /v1/comments/light`로 코멘트를 받아 화면에 주는 칩입니다.
테트리스 칩(finesse-api)과 같은 언어·같은 방식(Java 25, Spring Boot 4, 엔진 동기 호출, Resilience4j, Caffeine)으로 만들었고,
본체(gateway·comment-engine·config-repo)는 고치지 않았습니다. 엔진 코드는 보지 않고 `api` 모듈(계약)만 봅니다.

처음 버전(조각 13)은 Python(FastAPI)이었고, 측정(MSA 논문)에서 테트리스 칩과 조건을 맞추려고 Java로 다시 만들었습니다 (`h1-chess-before` 태그 뒤).
지표는 `체스 지표 계산 모듈 설계서 v0.1`을 따릅니다 (Python 칩의 지표 4개가 아님).

## 흐름

```
GET :8080/chess/api/comment/{username}
  gateway ─(chips/chess/gateway.yml)─▶ chess-api :8093 ─┬─▶ Lichess  (유저 1번 + 게임 NDJSON 1번)
                                                        └─▶ comment-engine :7001  POST /v1/comments/light
```

1. 통계 (`StatsService`, 통계 캐시): Lichess → 거르기 → 본인 기준으로 바꾸기 → 지표 → 하이라이트 판정·선정 (chess-calc)
2. 마감: 통계가 끝난 때부터 30초
3. 코멘트 캐시에 없으면 엔진 호출. 콜드스타트·고른 지표 0개면 엔진을 부르지 않음
4. 엔진이 못 쓴 항목·요약은 칩 대체 문장. 대체 문장이 섞인 응답은 캐시하지 않음

## 폴더

```
chess-calc/   지표 계산 (Spring 없음 — 체스 독립 앱도 같은 모듈을 씀)
  collector/    Lichess 클라이언트 (java.net.http, 한 번에 1건)
  preprocess/   거르기(GameFilter) · 본인 기준 변환(GameNormalizer) · 상대 가명(OpponentPseudonymizer)
  calculator/   설계서 5.1 ~ 5.9 계산기
  highlight/    하이라이트 판정·선정 (테트리스 HighlightJudge·HighlightSelector와 같은 방식)
  ChessStatsCalculator   순수 계산 입구 (게임 목록 → 결과). 지표 동일성 시험은 이 클래스로 함
  ChessCalculatorFacade  Lichess 호출 + 계산
chess-api/    Spring Boot 서비스 (화면 경로, 엔진 호출, 캐시, 에러 변환)
config/chess-api.yml   chess-api 설정 (포트, 엔진, Resilience4j, 캐시, Lichess, 지표)
gateway.yml   gateway에 /chess/api/** 경로를 꽂는 파일
compose.yml   본체 compose에 겹쳐 쓰는 칩 서비스
```

## 실행·시험

```powershell
.\gradlew.bat :chips:chess:chess-calc:test :chips:chess:chess-api:test
.\gradlew.bat :chips:chess:chess-api:bootRun     # 작업 폴더가 chips/chess/chess-api 라 ../config, ../../../config-repo 를 읽음
```

| 경로 | 내용 |
|---|---|
| `GET /chess/api/health` | 상태 |
| `GET /chess/api/comment/{username}` | 코멘트 (Lichess → 지표 → 엔진 → 화면 응답) |
| `GET /chess/api/engine-request/{username}` | 엔진에 보낼 요청 JSON (엔진은 부르지 않음, QA용). 보낼 항목이 없으면 204 |
| `GET /chess/api/stats/{username}` | 지표 계산 결과 (Java 칩에서 추가, 지표 확인용) |

모두 `?perf=bullet|blitz|rapid|classical`을 받습니다. 없으면 누적 판수가 가장 많은 시간 규칙.

화면 응답 (`comment`, Python 칩과 같은 모양이라 화면 `frontend/app.js`는 그대로):

```json
{
  "summary": "…",
  "highlights": [{"key": "delta_accuracy", "label": "정확도", "value_text": "+16.3%p", "sentence": "…"}],
  "speed": "blitz",
  "attempt_count": 1,
  "source": "Lichess"
}
```

| 에러 (`{error_code, message}`) | 코드 |
|---|---|
| `INVALID_USERNAME` | 400 |
| `USER_NOT_FOUND` (Lichess 404·닫힌 계정) | 404 |
| `NO_METRICS` (대국 기록 없음) | 422 |
| `SOURCE_UNAVAILABLE` (타임아웃·연결 실패·5xx·형식 오류) | 502 |
| `SOURCE_RATE_LIMITED` (Lichess 429, 또는 앞 호출을 20초 넘게 기다림) | 503 + `Retry-After` (429면 60) |
| `LLM_UNAVAILABLE` (엔진 503·닿지 않음·회로 열림) | 503 + `Retry-After` (엔진 값, 닿지 않음 5, 회로 열림 10) |
| `LLM_TIMEOUT` (엔진 504·답 없음) | 504 |
| `LLM_FORMAT` (엔진 502) | 502 |
| `INTERNAL_ERROR` (엔진 400 — 칩이 계약을 어김, `log.error`) | 500 |

## 테트리스 칩과 같게 둔 값 (측정 조건)

| 항목 | 값 |
|---|---|
| 엔진 호출 | 동기 HTTP, 연결 3초 |
| 다시 시도 (`engine`) | 2번(처음 + 1번), 간격 1초, 닿지 않을 때만 |
| 회로 차단기 (`engine`) | 최근 5번 중 50% 실패 → 10초 열림, 반열림 3번. 엔진이 에러로 답한 것은 세지 않음 |
| 통계·코멘트 캐시 | Caffeine AsyncCache, 1000개. 유지 시간은 `CHESS_STATS_CACHE_TTL`·`CHESS_COMMENT_CACHE_TTL`(기본 10분, 코멘트 캐시를 끄려면 `0s`) |
| 엔진 마감 | 체스 30초 (테트리스 light 40초) |
| 이미지 | 같은 Dockerfile, 관리 포트 4004, 헬스체크 readiness |

## 지표 (설계서 v0.1)

원천: `GET /api/user/{username}` + `GET /api/games/user/{username}` (NDJSON, rated, 1년, 최대 300판, 분석·시계·오프닝 포함).
토큰은 선택 (`CHESS_LICHESS_TOKEN`, 환경 변수로만).

하이라이트 후보 11개: `delta_accuracy` `delta_acpl` `delta_blunders` `delta_opening_accuracy` `delta_middlegame_accuracy`
`delta_endgame_accuracy` `color_split` `strength_split` `delta_comeback` `delta_clock_end` `after_loss_delta`

- 판정·선정은 테트리스와 같은 방식 (보통 범위 밖 정도 → 같은 묶음 감점 0.5 → 3개)
- **보통 범위는 임시값**입니다 (`HighlightSettings`, 버전 `provisional-2026-12-23`). 설계서 6.2절이 아직 정하지 않음
- reliability: 그 지표에 쓴 게임이 20판 미만이면 `insufficient` (`chess.calc.reliable-sample-games`, 제안값)
- 무작위로 고르는 부분이 없습니다. 같은 통계면 같은 엔진 요청이 나갑니다

설계서와 다르게 한 곳:

| 설계서 | 이 구현 | 이유 |
|---|---|---|
| 429면 1분 기다렸다 다시 | 기다리지 않고 바로 503 + `Retry-After: 60` | 화면 요청을 1분 붙잡지 않음 (테트리스 칩·Python 칩과 같음) |
| 주력 = 최근 1년 판수가 가장 많은 것 | 누적 판수(`perfs.*.games`)가 가장 많은 것 | 게임 목록을 받기 전에 정해야 함 |
| 제외 사유 6가지 | `NOT_MINE`(본인이 없는 게임) 추가 | 방어용. 정상 응답에서는 0 |

## 개인 식별자

유저명은 Lichess 조회에만 씁니다. 상대는 계산 전에 `Player_A`… 가명으로 바꾸고, 엔진 요청에는 유저명·상대·게임 id가 들어가지 않습니다 (시험으로 확인).
시험 데이터의 유저 id도 가명(`me`, `opp1`…)뿐입니다.

## 꽂기·빼기 (compose)

```powershell
$env:COMPOSE_FILE = "docker-compose.yml:chips/tetris/compose.yml:e2e/test-gen/compose.yml:chips/chess/compose.yml"
.\gradlew.bat build -x test
docker compose up -d --build --wait
curl.exe http://localhost:8080/chess/api/health
```

뽑기: `$env:COMPOSE_FILE = $null` → `docker compose up -d --remove-orphans`. 생성 서버 주소(`ENGINE_SERVERS`)는 이 칩이 주지 않습니다.

데이터 출처: [Lichess](https://lichess.org) 공개 API

# 테트리스 독립 앱 (MSA 논문 비교군)

tetris 칩의 조합 서비스(`chips/tetris/finesse-api`)와 엔진(`microservices/comment-engine`)을 **앱 하나**로 합친 것입니다.
통계(`tetris-analytics`)는 합치지 않고 서비스로 그대로 두고 HTTP로 부릅니다 (12/25 박덕현).

```
MSA      gateway → finesse-api ──HTTP──▶ comment-engine ──▶ 생성 서버
                        └──HTTP──▶ tetris-analytics
독립 앱  gateway → tetris-app [finesse-api 코드 → 엔진 복사본] ──▶ 생성 서버
                        └──HTTP──▶ tetris-analytics   (그대로)
```

## 어떻게 만들었나 (파생 방식)

원본은 main `0c33142` (#38 합치기 스위치 포함). 체스 독립 앱(`standalone/chess`)과 같은 규칙입니다.

| 커밋 | 내용 |
|---|---|
| 엔진 코드·설정을 그대로 복사 | `microservices/comment-engine/src/main/java` → `src/main/java/com/commentengine/engine`. **HTTP 입구 3개만 뺌** (`EngineController` · `EngineErrorHandler` · `CommentEngineApplication`). `config-repo/application.yml` · `comment-engine.yml` · `prompts/` → `config/` |
| finesse-api 코드·설정 파일을 그대로 복사 | `chips/tetris/finesse-api/src/main/java` → `src/main/java/com/finesse/composite`. **엔진 HTTP 호출 3개만 뺌** (`EngineHttp` · `EngineUnreachableException` · `EngineTimeoutException`)와 앱 클래스. `light-metrics.json` · `heavy-chapters.json` · Dockerfile 그대로 |
| 엔진 직접 호출로 묶음 | 아래 표의 파일만 새로 쓰거나 고침 |

| 파일 | 바꾼 것 |
|---|---|
| `EngineClient.java` | HTTP(`EngineHttp` + Resilience4j `engine`) 대신 엔진 `CommentService.light` · `section`을 메서드로 부름. 엔진 HTTP 입구가 하던 계약 검사(@Valid)는 Validator로, 엔진 에러(`EngineFailure`)는 같은 코드로. 부르는 쪽(`LightCommentService` · `EngineSectionCaller`)은 그대로 |
| `TetrisStandaloneApplication.java` | finesse-api 패키지와 엔진 패키지를 함께 띄움 |
| `config/tetris-app.yml` | 칩 설정에서 엔진 HTTP 호출 부분(`engine.base-url` · 타임아웃 · `resilience4j` engine)만 빼고, 설정 파일 위치를 `config/`로. **analytics 구간 Resilience4j는 그대로** |
| `build.gradle` · `application.yml` · `gateway.yml` · `compose.yml` · 시험 · `check-copy.sh` | 앱으로 띄우는 데 필요한 것 |

- **엔진 복사본은 고치지 않습니다.** 원본과 같은지는 `bash standalone/tetris/check-copy.sh`로 봅니다
- **화면 경로 · 응답 · 에러 코드 · 캐시 · 합치기 스위치(`light.cache.coalesce`) · 대체 문장 · 마감(light 40초, heavy 60초)은 칩과 같습니다**

### 없어지는 것 (구조 차이 그 자체)

| MSA | 독립 앱 |
|---|---|
| finesse-api → 엔진 HTTP (연결 3초 · 응답 45초) | 메서드 호출 |
| 그 구간의 Resilience4j `engine` (다시 시도 2번 · 회로 5번 중 50% · 10초) | 없음 — 걸 네트워크 구간이 없음 |
| 엔진 HTTP 입구 | `EngineClient`가 같은 검사 · 같은 코드로 |
| 엔진 컨테이너 따로 | 앱 안 (`comment-engine` 컨테이너는 띄우지 않음) |

남는 것: finesse-api → tetris-analytics HTTP와 그 구간의 Resilience4j `analytics`, 엔진 → 생성 서버 구간의 처리(엔진 복사본).

## 실행

```powershell
.\gradlew.bat :standalone:tetris:test
cd standalone\tetris; ..\..\gradlew.bat bootRun      # 작업 폴더가 standalone/tetris 라 config/ 를 읽음 (analytics는 따로 띄움)
```

compose (레포 루트에서, `.env`는 고치지 않음). tetris 칩과 경로가 같아서 같이 꽂지 않습니다.

```powershell
.\gradlew.bat build -x test
$env:COMPOSE_FILE = "docker-compose.yml:e2e/test-gen/compose.yml:standalone/tetris/compose.yml"
docker compose up -d --build --wait
```

- 이 파일을 겹치면 본체 `comment-engine` 컨테이너는 뜨지 않습니다 (프로필 `msa-engine`)
- `tetris-analytics`는 이 파일이 칩과 같은 정의로 띄웁니다

# 체스 독립 앱 (MSA 논문 비교군)

체스 칩(`chips/chess/chess-api`)과 엔진(`microservices/comment-engine`)을 **앱 하나**로 합친 것입니다.
MSA 구조(칩 → HTTP → 공유 엔진)와 같은 기능을, 엔진을 앱 안에 복사해 메서드로 부르는 구조로 만들어 비교합니다.

```
MSA      gateway → chess-api ──HTTP──▶ comment-engine ──▶ 생성 서버
독립 앱  gateway → chess-app [칩 코드 → 엔진 복사본] ────▶ 생성 서버
```

## 어떻게 만들었나 (파생 방식)

원본은 `h1-chess-before`(= `ef8bac2`) 위의 Java 체스 칩 커밋입니다. 커밋을 나눠서 무엇을 그대로 두고 무엇을 바꿨는지 보이게 했습니다.

| 커밋 | 내용 |
|---|---|
| 엔진 코드·설정을 그대로 복사 | `microservices/comment-engine/src/main/java` → `src/main/java/com/commentengine/engine`. **HTTP 입구 3개만 뺌** (`EngineController` · `EngineErrorHandler` · `CommentEngineApplication`). `config-repo/application.yml` · `comment-engine.yml` · `prompts/` → `config/` |
| 체스 칩 코드를 그대로 복사 | `chips/chess/chess-api/src/main/java` → `src/main/java/com/finesse/chess/api`. **엔진 HTTP 호출 3개만 뺌** (`EngineHttp` · `EngineUnreachableException` · `EngineTimeoutException`)와 앱 클래스 |
| 엔진 직접 호출로 묶음 | 아래 표의 파일만 새로 쓰거나 고침 |

| 파일 | 바꾼 것 |
|---|---|
| `EngineClient.java` | HTTP(`EngineHttp` + Resilience4j) 대신 엔진 `CommentService.light`를 메서드로 부름. 엔진 HTTP 입구가 하던 계약 검사(@Valid)는 Validator로, 엔진 에러(`EngineFailure`)는 같은 코드로 바꿈. 칩의 다른 코드가 보는 모양은 그대로 |
| `ChessStandaloneApplication.java` | 칩 패키지와 엔진 패키지를 함께 띄움 |
| `CommentService.java` (칩) | 빈 이름만 `chessCommentService` — 엔진에도 `CommentService` 빈이 있어 이름이 겹침 |
| `config/chess-app.yml` | 칩 설정에서 엔진 HTTP 호출 부분(`engine.base-url` · 타임아웃 · `resilience4j`)을 빼고, 프롬프트 폴더를 `config/prompts`로 |
| `build.gradle` · `application.yml` · `gateway.yml` · `compose.yml` · 시험 | 앱으로 띄우는 데 필요한 것 |

- **엔진 복사본은 고치지 않습니다.** 원본과 같은지는 `bash standalone/chess/check-copy.sh`로 봅니다 (변경 시나리오 `exp/h1-cN-mono` 브랜치에서는 일부러 다를 수 있음)
- **지표 계산은 MSA 칩과 같은 모듈**(`chips:chess:chess-calc`)을 씁니다. 지표 동일성을 클래스 수준에서 맞추려고
- **화면 경로 · 응답 · 에러 코드 · 캐시 · 대체 문장 · 마감 30초는 칩과 같습니다**

### 없어지는 것 (구조 차이 그 자체)

| MSA | 독립 앱 |
|---|---|
| 칩 → 엔진 HTTP 호출 (연결 3초 · 응답 35초) | 메서드 호출 |
| 그 구간의 Resilience4j (다시 시도 2번 · 회로 차단기 5번 중 50%) | 없음 — 걸 네트워크 구간이 없음 |
| 엔진 HTTP 입구 (계약 검사 · 에러 → HTTP 상태) | `EngineClient`가 같은 검사 · 같은 코드로 |
| 엔진 컨테이너 따로 (재배포 단위 2개) | 컨테이너 1개 |

엔진 → 생성 서버 구간(서버마다 한 번에 1건, 장애면 다른 서버로 3번, 닿지 않은 서버 30초 빼 둠)은 엔진 복사본이 그대로 합니다.

## 실행

```powershell
.\gradlew.bat :standalone:chess:test
cd standalone\chess; ..\..\gradlew.bat bootRun      # 작업 폴더가 standalone/chess 라 config/ 를 읽음
```

compose (레포 루트에서, `.env`는 고치지 않음). 체스 칩과 경로가 같아서 같이 꽂지 않습니다.

```powershell
.\gradlew.bat build -x test
$env:COMPOSE_FILE = "docker-compose.yml:e2e/test-gen/compose.yml:standalone/chess/compose.yml"
docker compose up -d --build --wait
curl.exe http://localhost:8080/chess/api/health
```

- 생성 서버 주소: `ENGINE_SERVERS` (본체 comment-engine과 같은 변수)
- gateway 헬스(`/actuator/health`)는 본체 설정(config-repo)에 comment-engine이 들어 있어서, 엔진 컨테이너를 띄우지 않으면 `services`가 DOWN으로 보입니다. chess-app은 UP
- 측정용 JVM 설정(`-Xms512m -Xmx512m` 등)은 `[measure]` 커밋에서 따로 넣습니다

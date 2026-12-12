# /frontend

Lichess 닉네임을 넣으면 체스 전적 지표와 AI 코멘트를 보여 주는 화면입니다.
Finesse(테트리스) 모놀리식 프론트를 복제해 체스로 바꿨습니다 — 구조(api → hooks → pages), 에러 처리, 상태 패턴은 같습니다.

## 스택

React 19 · TypeScript 6 · Vite 8 · Tailwind CSS 4 · Recharts 3 · Vitest 5 + Testing Library · oxlint

## 실행

Node **22.12 이상**이 필요합니다.

```bash
cd frontend
npm ci              # 의존성 설치
npm run dev:mock    # 백엔드 없이 가짜 응답으로 → http://localhost:5173
npm run dev         # 백엔드에 붙여서 (기본 http://localhost:8080, 아래 참고)
npm test            # 시험 1회
npm run lint        # oxlint
npm run build       # 타입 검사(tsc -b) + 프로덕션 빌드
```

백엔드가 다른 PC에서 돌면 `frontend/.env.local`에:

```
VITE_API_PROXY_TARGET=http://<그 PC 주소>:8080
```

## 가짜 응답 (`npm run dev:mock`)

닉네임으로 상황을 고릅니다 (`mock/plugin.ts`).

| 닉네임 | 상황 |
|---|---|
| 아무 닉네임 | 보통 유저 |
| `gm` | 칭호 있는 상위 유저 |
| `newbie` | 콜드스타트 — 코멘트 대신 "N판 남음" |
| `ghost` | 404 없는 닉네임 |
| `nogames` | 422 대국 기록 없음 |
| `busy` | 503 Lichess 요청 제한 (10초 뒤 다시 시도) |
| `aidown` | 코멘트만 503 (지표는 그대로, 8초 뒤 다시 시도) |
| `aislow` | 코멘트가 8초 걸림 |

## 구조

```
src/
  api/          백엔드와 닿는 유일한 곳. types.ts = 응답 모양 (docs/API_명세.md와 같음)
  hooks/        useStats · useLightComment — 키 기반 상태 패턴 (늦게 온 응답이 새 화면을 덮지 않음)
  pages/        LandingPage · ReportPage (라우터 없음, App이 username으로 전환)
  components/   화면 조각. report/ 아래가 결과 화면 패널
  lib/          React 없는 순수 함수 (닉네임 검사, 표기, 에러 문구, 차트 눈금, 최근 검색)
  mock/         가짜 데이터 (시험과 dev:mock이 같이 씀, 빌드에는 안 들어감)
mock/plugin.ts  dev:mock용 가짜 백엔드 (Vite 미들웨어)
nginx/          운영 Nginx 설정 (/api → BACKEND_UPSTREAM)
```

## Finesse(테트리스)에서 가져온 것 · 바꾼 것

| 가져온 것 | 바꾼 것 |
|---|---|
| 빌드 · 시험 · 린트 설정, Dockerfile · Nginx 구조 | 응답 모양과 화면 전부 (체스 지표) |
| `api/client.ts` — 모든 실패를 `ApiError{status, code, retryAfter}`로 | 헤비 뷰(SSE 챕터) — 체스 챕터가 정해지면 다음 단계 |
| `useStats` · `useLightComment` — 키 기반 상태, 전적 갱신 중 이전 결과 유지 | 닉네임 규칙 (Lichess: 2~30자) |
| Retry-After 카운트다운, 자동 재시도 없음 | 다국어(KO/EN) — 한국어만 |
| 최근 검색 5명 (이 브라우저에만) | 디자인 — 체스 사이트 분위기의 짙은 회갈색 |

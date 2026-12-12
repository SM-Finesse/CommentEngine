# Finesse Chess

Lichess 닉네임을 넣으면 체스 전적을 분석해 지표와 AI 코멘트를 보여 주는 서비스 — Finesse(테트리스) 모놀리식을 복제해 체스로 바꾼 버전입니다.

| 폴더 | 내용 | 담당 |
|---|---|---|
| `frontend/` | React 화면 (랜딩 · 결과) | 호준수 |
| `backend/` | (예정) Lichess 수집 · 지표 계산 · LLM 코멘트 | 정한비 |
| `docs/API_명세.md` | 프론트 ↔ 백엔드 계약 | 같이 |

```
브라우저 ─▶ Nginx(frontend :80) ─/api─▶ backend ─┬─▶ Lichess 공개 API
                                                 └─▶ LLM 서버
```

## 바로 보기 (백엔드 없이)

```bash
cd frontend
npm ci
npm run dev:mock     # http://localhost:5173 — 닉네임으로 상황 고르기는 frontend/README.md
```

자세한 실행 · 구조는 [frontend/README.md](frontend/README.md), API는 [docs/API_명세.md](docs/API_명세.md).

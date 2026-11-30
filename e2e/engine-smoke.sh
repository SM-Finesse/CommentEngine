#!/usr/bin/env bash
# 엔진이 compose 안에서 생성 서버(test-gen)까지 이어지는가 (엔진은 밖에 포트를 열지 않아 컨테이너 안에서 부른다)
#
#   1. POST /v1/comments/light   → 200, 응답에 items · failed · versions
#      test-gen 기본 문장은 영어가 섞여 CHARSET 검사에 걸리므로 항목이 failed[] 에 들어가는 게 정상이다
#   2. POST /v1/comments/section → 200, 응답에 status
#   3. 틀린 요청 (items 비었음)  → 400 INVALID_PAYLOAD
#   4. GET /v1/info              → 200, engine · prompt · model
#
# 본체와 칩, test-gen 이 docker compose 로 떠 있는 상태에서 레포 루트에서 실행한다:
#   bash e2e/engine-smoke.sh
# 예문에는 분야 단어를 쓰지 않는다.
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."

fail() { printf '\n실패: %s\n' "$*" >&2; exit 1; }

# 컨테이너 안 bash 의 /dev/tcp 로 엔진(7001)을 부른다. 결과는 CODE, BODY
call() { # 메서드, 경로, 몸통(없으면 빈 문자열)
  local out
  out=$(docker compose exec -T -e M="$1" -e P="$2" -e B="$3" comment-engine bash -c '
    exec 3<>/dev/tcp/localhost/7001
    len=$(printf %s "$B" | wc -c)
    printf "%s %s HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\nContent-Length: %s\r\nConnection: close\r\n\r\n%s" "$M" "$P" "$len" "$B" >&3
    cat <&3')
  CODE=$(printf '%s\n' "$out" | head -1 | awk '{print $2}')
  # 머리 줄을 지운 나머지 (chunked 로 와도 크기 줄만 섞일 뿐 칸 검사는 된다)
  BODY=$(printf '%s\n' "$out" | sed '1,/^\r\{0,1\}$/d' | tr -d '\r\n')
  echo "$1 $2 → $CODE $BODY"
}

ITEM='{"key":"avg_score","label":"평균 점수","meaning":"한 번에 얻은 점수의 평균","value_text":"+0.12","direction":"평균 점수가 높은 편입니다","degree":"mid","reliability":"sufficient","rules":[],"must_not":["초보"]}'

echo "== 1. light"
call POST /v1/comments/light "{\"context\":{\"name\":\"시험 페이지\",\"rules\":[]},\"items\":[$ITEM],\"deadline_ms\":30000}"
[ "$CODE" = "200" ] || fail "light 가 200 이 아님"
for k in '"items"' '"failed"' '"versions"'; do case "$BODY" in *$k*) ;; *) fail "light 응답에 $k 없음";; esac; done

echo "== 2. section"
call POST /v1/comments/section "{\"context\":{\"name\":\"시험 페이지\"},\"section\":{\"key\":\"basic\",\"title\":\"기본 지표\"},\"items\":[$ITEM],\"deadline_ms\":30000}"
[ "$CODE" = "200" ] || fail "section 이 200 이 아님"
case "$BODY" in *'"status"'*) ;; *) fail "section 응답에 status 없음";; esac

echo "== 3. 틀린 요청"
call POST /v1/comments/light '{"items":[],"deadline_ms":30000}'
[ "$CODE" = "400" ] || fail "틀린 요청이 400 이 아님"
case "$BODY" in *'"error_code":"INVALID_PAYLOAD"'*) ;; *) fail "INVALID_PAYLOAD 가 아님";; esac

echo "== 4. info"
call GET /v1/info ""
[ "$CODE" = "200" ] || fail "info 가 200 이 아님"
for k in '"engine"' '"prompt"' '"model"'; do case "$BODY" in *$k*) ;; *) fail "info 응답에 $k 없음";; esac; done

echo "== 통과: 엔진 → test-gen 까지 이어짐"

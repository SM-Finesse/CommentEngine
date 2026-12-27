#!/usr/bin/env bash
# 엔진 복사본이 원본과 같은지 본다 (레포 루트에서: bash standalone/tetris/check-copy.sh).
# 같으면 0, 다르면 다른 파일을 적고 1. 변경 시나리오 브랜치(exp/h1-cN-mono)에서는 일부러 다를 수 있다.
set -u
cd "$(dirname "$0")/../.."
fail=0
src=microservices/comment-engine/src/main/java/com/commentengine/engine
dst=standalone/tetris/src/main/java/com/commentengine/engine
skip='EngineController.java|EngineErrorHandler.java|CommentEngineApplication.java'   # HTTP 입구는 복사하지 않음
while read -r f; do
  rel=${f#$src/}
  if ! cmp -s "$f" "$dst/$rel"; then echo "다름: engine/$rel"; fail=1; fi
done < <(find "$src" -name '*.java' | grep -Ev "/($skip)$" | sort)
extra=$(find "$dst" -name '*.java' | sort | while read -r f; do r=${f#"$dst"/}; [ -f "$src/$r" ] || echo "$r"; done)
[ -n "$extra" ] && { echo "원본에 없는 파일: $extra"; fail=1; }
for f in application.yml comment-engine.yml prompts/sentence.yml prompts/summary.yml prompts/section.yml prompts/README.md; do
  cmp -s "config-repo/$f" "standalone/tetris/config/$f" || { echo "다름: config/$f"; fail=1; }
done
[ $fail -eq 0 ] && echo "엔진 복사본 = 원본 (HTTP 입구 3개 제외)"
exit $fail

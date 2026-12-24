package com.commentengine.engine;

/**
 * 생성 결과.
 *
 * @param text      생성 서버가 돌려준 문장 (빈 문자열일 수 있음 — 검사가 잡는다)
 * @param server    답한 서버 주소
 * @param elapsedMs 답한 서버에 보내고 받기까지 걸린 시간
 * @param tries     장애로 서버를 바꿔 보낸 것까지 센 횟수 (처음 1)
 */
public record Generated(String text, String server, long elapsedMs, int tries) {
}

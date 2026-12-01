package com.finesse.composite.heavy;

import com.commentengine.api.SectionRequest;

/**
 * 엔진 section 호출 자리 (조각 9 지침 2.1). {@link HeavyStream}은 엔진을 이 인터페이스로만 본다 —
 * 1일차 시험은 람다로 가짜를 넣고, 2일차에 {@code EngineClient}를 감싼 구현을 넣는다.
 * <p>
 * <b>예외를 던지지 않는다.</b> 엔진 에러·닿지 않음·회로 열림은 모두 {@link SectionOutcome}으로 바꿔 돌려준다 —
 * 챕터 하나가 실패해도 스트림은 {@code done}까지 가야 하기 때문이다.
 */
@FunctionalInterface
public interface SectionCaller {

    SectionOutcome call(SectionRequest request);
}

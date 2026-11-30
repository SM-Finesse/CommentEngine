package com.commentengine.engine.check;

/** 칩이 보낸 방향 문장(direction)을 다루는 도우미. 검사와 틀 조립이 같이 쓴다 */
public final class Directions {

    private Directions() {
    }

    /** 끝 마침표를 뗀다 (틀이 "{{direction}}." 처럼 붙이고, 검사는 마침표 없이 따라 쓴 것도 지워야 해서) */
    public static String withoutEndPeriod(String direction) {
        String s = direction == null ? "" : direction.strip();
        while (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1).stripTrailing();
        }
        return s;
    }
}

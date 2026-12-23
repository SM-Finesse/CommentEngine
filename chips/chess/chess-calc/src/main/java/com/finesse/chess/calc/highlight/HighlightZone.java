package com.finesse.chess.calc.highlight;

import java.util.Locale;

/** 판정 영역 (TETR.IO HighlightZone과 같음). HIGH·LOW = 보통 범위 밖, NORMAL = 범위 안(경계 포함), NONE = 값 없음 */
public enum HighlightZone {
    HIGH, NORMAL, LOW, NONE;

    /** "high" · "normal" · "low" · "none" */
    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}

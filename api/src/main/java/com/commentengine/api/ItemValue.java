package com.commentengine.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;

/**
 * 다중 값 지표의 값 하나 (C7). 한 항목이 값 여러 개를 가질 때 {@link Item#values()}에 넣는다.
 *
 * @param label     값 이름 (예: "Opener 성향")
 * @param valueText 표시할 값 (예: "+0.08"). 엔진 NUMBER 검사는 괄호 안이 이 값과 같으면 통과
 * @param direction 이 값의 방향 문장 (칩이 정함)
 */
public record ItemValue(
        @NotBlank String label,
        @NotBlank @JsonProperty("value_text") String valueText,
        @NotBlank String direction) {
}

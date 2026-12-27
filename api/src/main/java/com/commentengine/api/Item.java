package com.commentengine.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 해설 항목 하나.
 *
 * <p>C7 다중 값: {@code values}가 있으면 값 여러 개를 가진 항목이고, 이때는 {@code value_text}를 비워도 된다.
 * {@code values}가 없으면 예전과 같이 {@code value_text}가 꼭 있어야 한다 (옛 칩 · 옛 요청 그대로 통과).
 */
public record Item(
        @NotBlank String key,
        @NotBlank String label,
        @NotBlank String meaning,
        @JsonProperty("value_text") String valueText,
        @NotBlank String direction,
        @NotNull Degree degree,
        @NotBlank String reliability,
        List<String> rules,
        @JsonProperty("must_not") List<String> mustNot,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Valid List<ItemValue> values) {

    /** 값 하나짜리 항목 (C7 전과 같은 모양) */
    public Item(String key, String label, String meaning, String valueText, String direction, Degree degree,
                String reliability, List<String> rules, List<String> mustNot) {
        this(key, label, meaning, valueText, direction, degree, reliability, rules, mustNot, null);
    }

    /** 값이 여러 개인지 */
    @JsonIgnore
    public boolean multiValue() {
        return values != null && !values.isEmpty();
    }

    /** value_text와 values 중 하나는 있어야 한다 */
    @JsonIgnore
    @AssertTrue(message = "value_text 또는 values가 있어야 함")
    public boolean isValuePresent() {
        return multiValue() || (valueText != null && !valueText.isBlank());
    }
}

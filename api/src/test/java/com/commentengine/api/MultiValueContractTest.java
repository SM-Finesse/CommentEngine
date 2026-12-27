package com.commentengine.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** C7 다중 값: values가 있으면 value_text를 비워도 되고, 둘 다 없으면 잘못된 요청 */
class MultiValueContractTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private static final List<ItemValue> VALUES = List.of(new ItemValue("A 성향", "+0.08", "짙게 나타납니다."));

    private static Item item(String valueText, List<ItemValue> values) {
        return new Item("k", "라벨", "뜻", valueText, "방향", Degree.MID, "sufficient", List.of(), List.of(), values);
    }

    @Test
    void value_text와_values_중_하나는_있어야_한다() {
        assertTrue(validator.validate(item("+1", null)).isEmpty(), "예전 모양");
        assertTrue(validator.validate(item(null, VALUES)).isEmpty(), "다중 값");
        assertFalse(validator.validate(item(null, null)).isEmpty(), "둘 다 없음");
        assertFalse(validator.validate(item(null, List.of(new ItemValue("A", "", "방향")))).isEmpty(), "값 칸 비었음");
    }

    @Test
    void 값_하나짜리_항목의_JSON에는_values가_없다() {
        JsonMapper json = JsonMapper.builder().build();
        String single = json.writeValueAsString(item("+1", null));
        assertFalse(single.contains("values"));
        Item back = json.readValue("{\"key\":\"k\",\"label\":\"l\",\"meaning\":\"m\",\"value_text\":\"+1\","
                + "\"direction\":\"d\",\"degree\":\"mid\",\"reliability\":\"sufficient\"}", Item.class);
        assertEquals(null, back.values());
        assertFalse(back.multiValue());
    }
}

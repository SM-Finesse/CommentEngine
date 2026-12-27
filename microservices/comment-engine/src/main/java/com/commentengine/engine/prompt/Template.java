package com.commentengine.engine.prompt;

import com.commentengine.engine.Decoding;
import com.commentengine.engine.check.CheckSettings;
import com.commentengine.engine.check.TemplateKind;
import java.util.Map;

/**
 * 틀 파일 하나 (config-repo/prompts/*.yml). 칸 뜻은 config-repo/prompts/README.md 1장.
 *
 * @param kind             sentence · summary · section
 * @param version          응답 versions.prompt 에 담는 틀 버전
 * @param decoding         생성 서버에 그대로 보내는 값
 * @param check            검사 설정 (길이 · 강도 금지 표현 · 노출 표시어)
 * @param system           system 메시지 본문
 * @param user             user 메시지 본문
 * @param valueLine        다중 값 항목(C7)의 값 한 줄 (section). 없으면 null
 * @param itemLine         항목이 여러 개인 틀에서 항목 한 줄 (summary · section). 없으면 null
 * @param degreeRules      {{degree_rule}} 에 넣을 줄. 키는 strong · weak · mid · zero
 * @param reliabilityRules {{reliability_rule}} 에 넣을 줄. 키는 insufficient 등
 */
public record Template(
        TemplateKind kind,
        String version,
        Decoding decoding,
        CheckSettings check,
        String system,
        String user,
        String itemLine,
        String valueLine,
        Map<String, String> degreeRules,
        Map<String, String> reliabilityRules) {

    public Template {
        degreeRules = Map.copyOf(degreeRules);
        reliabilityRules = Map.copyOf(reliabilityRules);
    }
}

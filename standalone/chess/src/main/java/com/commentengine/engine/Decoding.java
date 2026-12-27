package com.commentengine.engine;

/** 생성 설정. 틀의 decoding 칸 → 생성 서버의 temperature · top_p · max_tokens */
public record Decoding(double temperature, double topP, int maxTokens) {
}

package com.commentengine.engine;

/** 생성 서버에 보내는 메시지 한 칸. role은 system · user · assistant */
public record Message(String role, String content) {

    public static Message system(String content) {
        return new Message("system", content);
    }

    public static Message user(String content) {
        return new Message("user", content);
    }
}

package com.finesse.composite;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 테트리스 독립 앱 — finesse-api 코드(com.finesse.composite)와 엔진 복사본(com.commentengine.engine)을 한 앱으로 띄운다.
 * finesse-api의 FinesseApiApplication 자리. 엔진의 CommentEngineApplication은 복사하지 않았다.
 * 통계(tetris-analytics)는 합치지 않고 지금처럼 HTTP로 부른다.
 */
@SpringBootApplication(scanBasePackages = {"com.finesse.composite", "com.commentengine.engine"})
public class TetrisStandaloneApplication {

    public static void main(String[] args) {
        SpringApplication.run(TetrisStandaloneApplication.class, args);
    }
}

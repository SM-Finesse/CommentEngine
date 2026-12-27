package com.finesse.chess.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 체스 독립 앱 — 칩 코드(com.finesse.chess.api)와 엔진 복사본(com.commentengine.engine)을 한 앱으로 띄운다.
 * 칩의 ChessApiApplication 자리. 엔진의 CommentEngineApplication은 복사하지 않았다.
 */
@SpringBootApplication(scanBasePackages = {"com.finesse.chess.api", "com.commentengine.engine"})
@ConfigurationPropertiesScan
public class ChessStandaloneApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChessStandaloneApplication.class, args);
    }
}

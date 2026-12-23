package com.finesse.chess.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** chess 칩 서비스 — gateway의 /chess/api/** 가 여기로 온다 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ChessApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChessApiApplication.class, args);
    }
}

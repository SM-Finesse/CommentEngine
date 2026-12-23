package com.finesse.chess.api;

import com.finesse.chess.calc.ChessCalcSettings;
import com.finesse.chess.calc.ChessCalculatorFacade;
import com.finesse.chess.calc.ChessStatsCalculator;
import com.finesse.chess.calc.collector.LichessClient;
import com.finesse.chess.calc.highlight.HighlightSettings;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 지표 계산 모듈(chess-calc)을 설정값으로 만든다 */
@Configuration
public class ChessConfiguration {

    /** lichess.* */
    @ConfigurationProperties("lichess")
    public record LichessProperties(String baseUrl, Duration connectTimeout, Duration userTimeout,
                                    Duration gamesTimeout, Duration queueTimeout, Duration backoff, String token) {
    }

    /** chess.calc.* · chess.highlight.* — 적지 않은 칸은 설계서 기본값 */
    @ConfigurationProperties("chess")
    public record ChessProperties(ChessCalcSettings calc, HighlightSettings highlight) {
        public ChessProperties {
            calc = calc == null ? ChessCalcSettings.defaults() : calc;
            highlight = highlight == null ? HighlightSettings.defaults() : highlight;
        }
    }

    @Bean
    LichessClient lichessClient(LichessProperties p) {
        return new LichessClient(p.baseUrl(), p.connectTimeout(), p.userTimeout(), p.gamesTimeout(), p.queueTimeout(),
                p.backoff(), p.token());
    }

    @Bean
    ChessStatsCalculator chessStatsCalculator(ChessProperties p) {
        return new ChessStatsCalculator(p.calc(), p.highlight());
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ChessCalculatorFacade chessCalculatorFacade(LichessClient client, ChessStatsCalculator calculator, Clock clock) {
        return new ChessCalculatorFacade(client, calculator, clock);
    }
}

package com.finesse.chess.calc.calculator;

import com.finesse.chess.calc.domain.GameRecord;
import com.finesse.chess.calc.domain.Results.ResultSummary;
import java.util.List;

/** 5.1 결과 요약 */
public final class ResultSummaryCalculator {

    private ResultSummaryCalculator() {
    }

    public static ResultSummary calculate(List<GameRecord> games) {
        List<GameRecord> white = games.stream().filter(g -> g.color() == GameRecord.Color.WHITE).toList();
        List<GameRecord> black = games.stream().filter(g -> g.color() == GameRecord.Color.BLACK).toList();
        int losses = Stats.count(games, GameRecord.Result.LOSS);
        long flagLosses = games.stream()
                .filter(g -> g.result() == GameRecord.Result.LOSS && "outoftime".equals(g.status()))
                .count();
        return new ResultSummary(
                games.size(),
                Stats.count(games, GameRecord.Result.WIN),
                Stats.count(games, GameRecord.Result.DRAW),
                losses,
                Stats.scoreRate(games),
                white.size(),
                black.size(),
                white.isEmpty() ? null : Stats.scoreRate(white),
                black.isEmpty() ? null : Stats.scoreRate(black),
                losses == 0 ? null : (double) flagLosses / losses);
    }

    /** color_split = 백 점수율 − 흑 점수율. 한쪽 색이 minGames판 미만이면 null (설계서 6.1절) */
    public static Double colorSplit(ResultSummary s, int minGames) {
        if (s.whiteGames() < minGames || s.blackGames() < minGames) {
            return null;
        }
        return s.whiteScoreRate() - s.blackScoreRate();
    }
}

package com.finesse.chess.calc.domain;

/** 한 플레이어의 엔진 분석 요약 (lichess players.{color}.analysis). 칸이 없으면 null */
public record PlayerAnalysis(
        Integer accuracy,
        Integer acpl,
        Integer inaccuracy,
        Integer mistake,
        Integer blunder,
        Integer openingAccuracy,
        Integer middlegameAccuracy,
        Integer endgameAccuracy) {
}

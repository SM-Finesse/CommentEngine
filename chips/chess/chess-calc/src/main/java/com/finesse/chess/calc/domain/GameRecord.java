package com.finesse.chess.calc.domain;

import java.util.List;

/**
 * 본인 기준으로 바꾼 게임 하나 (설계서 4.2절). 계산은 이 형태만 쓴다.
 *
 * @param playedAt     시작 시각(ms, createdAt)
 * @param endedAt      마지막 수 시각(ms, lastMoveAt)
 * @param score        승 1 · 무 0.5 · 패 0
 * @param myRating     본인 시작 레이팅
 * @param myRatingDiff 이 게임으로 바뀐 본인 레이팅 (없으면 null)
 * @param opponentId   상대 가명 (Player_A …). 닉네임 원문은 담지 않는다
 * @param myAnalysis   본인 엔진 분석 요약 (분석되지 않은 게임이면 null)
 * @param myEvals      본인 기준 센티폰, ply 순 (분석되지 않았으면 null, 그 수 평가가 없으면 원소 null)
 * @param clockTotal   기준 시간 T(초). 시계 정보가 없으면 null
 * @param myClocks     본인 수마다 남은 시간(센티초). 시계 정보가 없으면 빈 목록
 */
public record GameRecord(
        String gameId,
        long playedAt,
        long endedAt,
        String perf,
        String status,
        Color color,
        Result result,
        double score,
        int myRating,
        int oppRating,
        Integer myRatingDiff,
        boolean oppProvisional,
        String opponentId,
        int plies,
        PlayerAnalysis myAnalysis,
        PlayerAnalysis oppAnalysis,
        List<Integer> myEvals,
        Integer clockInitial,
        Integer clockIncrement,
        Integer clockTotal,
        List<Integer> myClocks,
        List<Integer> oppClocks,
        String openingEco,
        String openingName,
        String openingFamily) {

    public enum Color { WHITE, BLACK }

    public enum Result { WIN, DRAW, LOSS }

    public GameRecord {
        myClocks = myClocks == null ? List.of() : List.copyOf(myClocks);
        oppClocks = oppClocks == null ? List.of() : List.copyOf(oppClocks);
        myEvals = myEvals == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(myEvals));
    }

    /** 게임 후 본인 레이팅 (ratingDiff가 없으면 시작 레이팅) */
    public int ratingAfter() {
        return myRating + (myRatingDiff == null ? 0 : myRatingDiff);
    }

    /** 본인·상대 엔진 분석이 모두 있는 게임 (설계서 5.4절) */
    public boolean analysed() {
        return myAnalysis != null && oppAnalysis != null;
    }
}

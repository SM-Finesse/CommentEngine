package com.finesse.chess.calc.collector;

import java.util.List;

/**
 * GET /api/games/user/{username} (NDJSON) 한 줄 = 게임 하나 (설계서 3.2절). 지표 계산에 쓰는 칸만 받는다.
 * 필드 정의는 lichess 공식 OpenAPI 스펙(lichess-org/api, doc/specs)의 GameJson 기준.
 *
 * @param analysis 수(ply)마다 평가값 — 백 기준 센티폰(eval) 또는 메이트까지 수(mate). 분석된 게임에만 있다
 * @param clocks   수마다 그 수를 둔 쪽의 남은 시간(센티초). clocks=true로 받았을 때만 있다
 */
public record LichessGame(
        String id,
        Boolean rated,
        String variant,
        String speed,
        String perf,
        Long createdAt,
        Long lastMoveAt,
        String status,
        String winner,
        Players players,
        Opening opening,
        String moves,
        Clock clock,
        List<Integer> clocks,
        List<Eval> analysis,
        Division division) {

    public record Players(Player white, Player black) {
    }

    /** aiLevel이 있고 user가 없으면 컴퓨터 상대 */
    public record Player(User user, Integer rating, Integer ratingDiff, Boolean provisional, Integer aiLevel,
                         Analysis analysis) {
    }

    /** 게임 속 유저 — id는 소문자 유저명. name(닉네임 원문)은 받지 않는다 (가명처리, 설계서 4.3절) */
    public record User(String id) {
    }

    /** 플레이어별 엔진 분석 요약. phases는 국면별 정확도(그 국면까지 가지 않았으면 칸이 없다) */
    public record Analysis(Integer inaccuracy, Integer mistake, Integer blunder, Integer acpl, Integer accuracy,
                           Phases phases) {
    }

    public record Phases(Integer opening, Integer middlegame, Integer endgame) {
    }

    public record Eval(Integer eval, Integer mate) {
    }

    /** 초 단위. totalTime = initial + 40 × increment (lichess가 정한 예상 총 시간) */
    public record Clock(Integer initial, Integer increment, Integer totalTime) {
    }

    public record Opening(String eco, String name, Integer ply) {
    }

    public record Division(Integer middle, Integer end) {
    }
}

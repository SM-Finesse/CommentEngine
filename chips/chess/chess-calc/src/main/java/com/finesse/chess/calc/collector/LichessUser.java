package com.finesse.chess.calc.collector;

import java.util.Map;

/**
 * GET /api/user/{username} (설계서 3.1절 호출 1). 계정 상태와 시간 규칙별 레이팅만 받는다.
 * 닉네임 원문·프로필은 받지 않는다.
 *
 * @param perfs 시간 규칙(bullet·blitz·rapid·classical …)별 레이팅. 퍼즐처럼 모양이 다른 칸은 값이 비어 있다
 */
public record LichessUser(String id, Boolean disabled, Boolean tosViolation, Map<String, Perf> perfs) {

    /**
     * @param prov 잠정 레이팅 (아직 판수가 적음)
     */
    public record Perf(Integer games, Integer rating, Integer rd, Integer prog, Boolean prov) {
    }

    public Perf perf(String name) {
        return perfs == null ? null : perfs.get(name);
    }

    /** 시간 규칙의 누적 판수 (없으면 0) */
    public int games(String perfName) {
        Perf p = perf(perfName);
        return p == null || p.games() == null ? 0 : p.games();
    }

    public boolean closed() {
        return Boolean.TRUE.equals(disabled) || Boolean.TRUE.equals(tosViolation);
    }
}

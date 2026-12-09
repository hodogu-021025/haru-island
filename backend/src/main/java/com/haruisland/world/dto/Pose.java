package com.haruisland.world.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 아바타 위치 하나. 클라이언트가 {@code /app/island/{islandId}/move}로 보내는 본문이고, 서버는 접속자마다 마지막 것을 메모리에 둔다
 * (specs/world.md).
 *
 * <p>예: {@code { "seq": 1042, "x": 12.3, "z": -4.1, "rotY": 1.57, "animState": "WALK" }}
 *
 * @param seq 보낼 때마다 1씩 늘어나는 번호. 받는 쪽이 늦게 온 옛 위치를 버리는 데 쓴다
 * @param x 땅 위 위치 (미터)
 * @param z 땅 위 위치 (미터)
 * @param rotY 바라보는 방향 (라디안)
 * @param animState 동작 (예: {@code IDLE}, {@code WALK}). 종류는 3D 쪽이 정하므로 서버는 모양만 확인한다
 */
public record Pose(
        @NotNull @PositiveOrZero Long seq,
        @NotNull Double x,
        @NotNull Double z,
        @NotNull Double rotY,
        @NotNull @Pattern(regexp = "[A-Z_]{1,20}") String animState) {

    /** JSON의 아주 큰 수(예: 1e999)는 무한대로 읽힌다. 다른 사람 화면이 깨지지 않게 막는다. */
    @JsonIgnore
    @AssertTrue(message = "좌표는 유한한 숫자여야 합니다")
    public boolean isFinite() {
        return x == null
                || z == null
                || rotY == null
                || (Double.isFinite(x) && Double.isFinite(z) && Double.isFinite(rotY));
    }
}

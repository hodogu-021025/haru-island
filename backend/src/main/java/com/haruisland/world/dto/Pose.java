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

    /**
     * 섬 가운데에서 x·z 각각 이만큼(미터) 안의 좌표만 받는다. 섬 땅은 한 칸 4m를 가운데에서 ±3칸 깔아 ±14m이고, 아바타는 가장자리에서 0.4m
     * 띄워 선다 (프론트 {@code features/world/terrain/islandLayout.ts}). 정상 화면은 땅 밖으로 나가지 않으므로 이 밖의 좌표는 고친 클라이언트가 보낸
     * 것이다. 섬을 조금 넓혀도 정상 이동이 막히지 않게 땅 끝보다 넉넉히 잡았다. <b>섬을 이보다 넓히면 이 값도 함께 바꾼다</b> (specs/world.md).
     */
    public static final double MAX_ABS_METERS = 20;

    /** JSON의 아주 큰 수(예: 1e999)는 무한대로 읽힌다. 다른 사람 화면이 깨지지 않게 막는다. */
    @JsonIgnore
    @AssertTrue(message = "좌표는 유한한 숫자여야 합니다")
    public boolean isFinite() {
        return x == null
                || z == null
                || rotY == null
                || (Double.isFinite(x) && Double.isFinite(z) && Double.isFinite(rotY));
    }

    /**
     * 섬 밖 멀리(가운데에서 x·z 각각 {@link #MAX_ABS_METERS}m 밖)의 좌표를 막는다. 다른 사람 화면에 엉뚱한 자리로 퍼지거나 거리 계산(말풍선·음성)에
     * 쓰이지 않게 한다. 무한대·NaN은 {@link #isFinite()}가 따로 알린다.
     */
    @JsonIgnore
    @AssertTrue(message = "좌표가 섬 범위를 벗어났습니다")
    public boolean isOnIsland() {
        return x == null
                || z == null
                || !Double.isFinite(x)
                || !Double.isFinite(z)
                || (Math.abs(x) <= MAX_ABS_METERS && Math.abs(z) <= MAX_ABS_METERS);
    }
}

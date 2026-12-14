package com.haruisland.common.time;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 현재 시각과 오늘 날짜를 꺼내는 한 곳.
 *
 * <p>Instant.now(), LocalDate.now()를 곳곳에서 직접 부르지 않고 이 클래스를 주입받아 쓴다. 서버·DB·컨테이너의 기본 시간대가 UTC라서,
 * 한국 날짜가 필요한 계산을 각자 하면 오전 0~9시에 하루 전 날짜가 나온다.
 */
@Component
@RequiredArgsConstructor
public class AppTime {

    /** "오늘", "이번 주", 하루 기록 날짜처럼 한국 날짜가 필요한 계산에만 쓴다. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final Clock clock;

    /**
     * 현재 시각.
     *
     * <p>PostgreSQL이 마이크로초까지만 저장하므로 거기서 자른다. 자르지 않으면 저장하기 전 값과 다시 읽은 값이 달라진다.
     */
    public Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    /** 한국 날짜 기준의 오늘. */
    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZONE);
    }

    /** 한국 날짜의 0시를 시각으로 바꾼다. 날짜 범위 조회("오늘 0시 ~ 내일 0시")에 쓴다. */
    public Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZONE).toInstant();
    }
}

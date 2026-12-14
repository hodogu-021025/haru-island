package com.haruisland.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * 테스트에서 시각을 마음대로 정할 수 있는 시계.
 *
 * <p>고정하지 않으면 실제 시각을 돌려준다. 통합 테스트는 모두 이 시계를 쓰므로, 테스트마다 앱을 새로 띄우지 않고도 "자정 직전", "월요일" 같은
 * 경우를 만들 수 있다. 고정했으면 테스트가 끝날 때 {@link #reset()}으로 되돌린다.
 */
public class MutableClock extends Clock {

    private volatile Instant fixed;

    public void fixAt(Instant instant) {
        this.fixed = instant;
    }

    public void reset() {
        this.fixed = null;
    }

    @Override
    public Instant instant() {
        Instant current = fixed;
        return current != null ? current : Instant.now();
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    /** 시간대만 바꾼 시계도 같은 시각을 따르게 한다 (고정하면 함께 고정됨). */
    @Override
    public Clock withZone(ZoneId zone) {
        MutableClock source = this;
        return new Clock() {
            @Override
            public Instant instant() {
                return source.instant();
            }

            @Override
            public ZoneId getZone() {
                return zone;
            }

            @Override
            public Clock withZone(ZoneId other) {
                return source.withZone(other);
            }
        };
    }
}

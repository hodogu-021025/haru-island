package com.haruisland.common.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.auditing.AuditingHandler;

/**
 * JPA Auditing에 우리 시계가 실제로 연결돼 있는지 확인한다.
 *
 * <p>뼈대에는 아직 테이블이 없어서 DB에 저장하지 않고, Auditing이 값을 채우는 부분만 직접 부른다. 저장했을 때 created_at이 채워지는지는
 * 첫 엔티티의 테스트에서 확인한다.
 */
@IntegrationTest
class JpaAuditingWiringTest {

    static class Sample extends BaseTimeEntity {}

    @Autowired
    AuditingHandler auditingHandler;

    @Autowired
    MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @DisplayName("만든·고친 시각은 고정한 시계를 따른다")
    void auditingUsesAppClock() {
        clock.fixAt(Instant.parse("2026-12-03T10:00:00.123456789Z"));
        Sample sample = new Sample();

        auditingHandler.markCreated(sample);

        Instant expected = Instant.parse("2026-12-03T10:00:00.123456Z");
        assertThat(sample.getCreatedAt()).isEqualTo(expected);
        assertThat(sample.getUpdatedAt()).isEqualTo(expected);

        clock.fixAt(Instant.parse("2026-12-04T00:00:00Z"));
        auditingHandler.markModified(sample);

        assertThat(sample.getCreatedAt()).isEqualTo(expected);
        assertThat(sample.getUpdatedAt()).isEqualTo(Instant.parse("2026-12-04T00:00:00Z"));
    }
}

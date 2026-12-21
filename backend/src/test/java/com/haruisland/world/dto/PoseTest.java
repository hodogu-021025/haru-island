package com.haruisland.world.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 이동 본문의 좌표 검사 (specs/world.md 서버). 앱을 띄우지 않고 검사기만 직접 돌린다. 메시지로 거부되는 흐름은 IslandPresenceTest가 본다.
 */
class PoseTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    private static final String OFF_ISLAND = "좌표가 섬 범위를 벗어났습니다";
    private static final String NOT_FINITE = "좌표는 유한한 숫자여야 합니다";

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static List<String> violations(double x, double z) {
        return VALIDATOR.validate(new Pose(1L, x, z, 0.0, "WALK")).stream()
                .map(ConstraintViolation::getMessage)
                .toList();
    }

    @ParameterizedTest(name = "({0}, {1})")
    @CsvSource({"0, 0", "13.6, -13.6", "20, 20", "-20, -20"})
    @DisplayName("섬 땅과 그 둘레 여유(가운데에서 x·z 각각 20m 안, 경계 포함)는 통과한다")
    void acceptsOnIsland(double x, double z) {
        assertThat(violations(x, z)).isEmpty();
    }

    @ParameterizedTest(name = "({0}, {1})")
    @CsvSource({"20.001, 0", "0, -20.001", "1e300, 0", "0, -1e300"})
    @DisplayName("가운데에서 x나 z가 20m를 넘으면 섬 범위를 벗어났다고 거부한다")
    void rejectsOffIsland(double x, double z) {
        assertThat(violations(x, z)).containsExactly(OFF_ISLAND);
    }

    @Test
    @DisplayName("무한대는 유한한 숫자가 아니라는 이유 하나로만 거부한다 (범위 이유를 겹쳐 알리지 않음)")
    void reportsInfinityOnce() {
        assertThat(violations(Double.POSITIVE_INFINITY, 0)).containsExactly(NOT_FINITE);
        assertThat(violations(0, Double.NaN)).containsExactly(NOT_FINITE);
    }
}

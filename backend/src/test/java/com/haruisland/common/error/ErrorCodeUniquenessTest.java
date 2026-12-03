package com.haruisland.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

/**
 * 프론트는 code 값으로만 분기하므로, 기능마다 따로 만든 에러 코드 enum끼리 같은 이름을 쓰면 안 된다.
 *
 * <p>com.haruisland 아래의 모든 {@link ErrorCode} enum을 찾아 코드 문자열이 겹치지 않는지 확인한다. 새 기능의 enum도 따로 등록하지 않아도
 * 자동으로 확인된다.
 */
class ErrorCodeUniquenessTest {

    @Test
    @DisplayName("기능마다 만든 에러 코드 이름이 서로 겹치지 않는다")
    void errorCodesAreUnique() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(ErrorCode.class));

        Map<String, List<String>> owners = new HashMap<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.haruisland")) {
            Class<?> type = Class.forName(candidate.getBeanClassName());
            if (!type.isEnum()) {
                continue;
            }
            for (Object constant : type.getEnumConstants()) {
                String code = ((ErrorCode) constant).code();
                owners.computeIfAbsent(code, key -> new ArrayList<>()).add(type.getSimpleName());
            }
        }

        assertThat(owners).containsKeys("INVALID_INPUT", "ACCESS_TOKEN_INVALID");
        assertThat(owners)
                .as("같은 에러 코드를 여러 enum이 쓰고 있다")
                .allSatisfy((code, types) -> assertThat(types).as(code).hasSize(1));
    }
}

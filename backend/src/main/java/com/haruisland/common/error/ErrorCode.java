package com.haruisland.common.error;

import org.springframework.http.HttpStatus;

/**
 * 에러 코드. 기능마다 enum으로 구현한다 (예: IslandErrorCode).
 *
 * <p>프론트는 {@link #code()} 값으로만 분기하므로, 한 번 정한 이름은 바꾸지 않는다. 새 코드를 만들면 설계 문서의 에러 표에도 추가한다.
 */
public interface ErrorCode {

    HttpStatus status();

    /** 사용자에게 보여 줄 수 있는 기본 문구. */
    String message();

    /** enum이 구현하면 상수 이름이 그대로 쓰인다. */
    String name();

    default String code() {
        return name();
    }
}

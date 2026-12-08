package com.haruisland.common.error;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/** DB 제약 위반에서 어느 제약에 걸렸는지 꺼낸다. 기능 서비스가 제약 이름으로 더 정확한 에러 코드를 고를 때 쓴다. */
public final class ConstraintNames {

    private ConstraintNames() {}

    /** @return 제약 이름. Hibernate가 알려 주지 않으면 null */
    public static String of(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException cause ? cause.getConstraintName() : null;
    }
}

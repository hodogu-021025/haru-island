package com.haruisland.common.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.test.context.support.WithSecurityContext;

/**
 * 테스트에서 로그인한 요청을 만든다.
 *
 * <p>Spring의 {@code @WithMockUser}는 {@link AuthUser}가 아닌 다른 객체를 넣어서, 컨트롤러의 {@code @AuthenticationPrincipal
 * AuthUser}가 null이 된다. 그래서 이 애너테이션을 쓴다.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@WithSecurityContext(factory = WithAuthUserSecurityContextFactory.class)
public @interface WithAuthUser {

    long userId() default 1L;

    Role role() default Role.USER;
}

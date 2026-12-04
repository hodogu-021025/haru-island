package com.haruisland.auth.controller;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 로그인 없이 부르는 가입·로그인 API의 IP당 호출 제한 (한도는 {@code app.rate-limit.public-api}).
 *
 * <p>{@link IpRateLimitInterceptor}가 컨트롤러 메서드보다 먼저 센다. 메서드 안에서 세면 입력값 검사({@code @Valid})에 걸린 요청은 세지지
 * 않아서, 형식이 틀린 요청을 무한히 보낼 수 있다.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@interface IpRateLimited {

    /** 호출 제한 이름. API마다 다르게 지어 서로 횟수를 나눠 쓰지 않게 한다. */
    String value();
}

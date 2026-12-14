package com.haruisland.auth.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 비밀번호 실패 횟수 제한 (specs/rate-limit.md "로그인 실패"). 로그인과 탈퇴 본인 확인이 <b>같은 횟수</b>를 쓴다.
 *
 * <p>두 곳이 같은 횟수를 쓰려면 세는 기준(이메일 + IP)의 모양이 글자 하나까지 같아야 해서 여기 한 곳에서 만든다. 이메일만으로 세면 남이 일부러
 * 틀려서 내 계정을 잠글 수 있으므로 IP를 붙인다.
 */
@Component
@RequiredArgsConstructor
class PasswordAttemptLimiter {

    private static final String NAME = "login-fail";

    private final RateLimiter rateLimiter;
    private final RateLimitProperties limits;

    /**
     * 비밀번호를 비교하기 <b>전에</b> 부른다. 시도를 먼저 세므로, 동시에 몇 건이 와도 비교는 한도까지만 한다.
     *
     * @param email 저장할 때와 같은 방식으로 정리한 이메일 ({@code User.normalizeEmail})
     * @throws BusinessException 한도를 넘었으면 {@code 429 TOO_MANY_REQUESTS}
     */
    void begin(String email, String clientIp) {
        if (!rateLimiter.tryAttempt(NAME, subject(email, clientIp), limits.loginFailure())) {
            throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
        }
    }

    /** 비밀번호가 틀렸다. 한도에 닿으면 그때부터 막는다. */
    void failed(String email, String clientIp) {
        rateLimiter.recordFailure(NAME, subject(email, clientIp), limits.loginFailure());
    }

    /** 비밀번호가 맞았다. 쌓인 횟수를 지운다. */
    void succeeded(String email, String clientIp) {
        rateLimiter.clearFailures(NAME, subject(email, clientIp));
    }

    private static String subject(String email, String clientIp) {
        return email + ":" + clientIp;
    }
}

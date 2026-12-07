package com.haruisland.auth.service;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.LoginRequest;
import com.haruisland.auth.dto.Password;
import com.haruisland.auth.dto.SignupRequest;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimit;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.WorldFacade;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 이메일·비밀번호 로그인 (specs/auth.md).
 *
 * <p>가입 여부가 드러나지 않게 한다: 없는 이메일과 틀린 비밀번호는 응답도, 걸리는 시간도, 실패 횟수를 세는 방식도 같다. 정지 여부는 비밀번호가
 * 맞을 때만 알려 준다.
 */
@Service
public class LoginService {

    private static final String FAILURE_LIMIT_NAME = "login-fail";

    /** 저장된 이메일은 모두 이 모양이라, 다른 글자가 든 이메일은 DB를 보지 않아도 없는 이메일이다. */
    private static final Pattern STORED_EMAIL = Pattern.compile(SignupRequest.EMAIL_CHARACTERS);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties limits;
    private final LoginAccountService loginAccountService;
    private final TokenIssuer tokenIssuer;
    private final RefreshTokenStore refreshTokenStore;
    private final WorldFacade worldFacade;

    /** 없는 이메일일 때 대신 비교할 해시. 실제 해시와 같은 인코더로 만들어 비교에 걸리는 시간을 맞춘다. */
    private final String dummyPasswordHash;

    public LoginService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            RateLimiter rateLimiter,
            RateLimitProperties limits,
            LoginAccountService loginAccountService,
            TokenIssuer tokenIssuer,
            RefreshTokenStore refreshTokenStore,
            WorldFacade worldFacade) {
        this.worldFacade = worldFacade;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.limits = limits;
        this.loginAccountService = loginAccountService;
        this.tokenIssuer = tokenIssuer;
        this.refreshTokenStore = refreshTokenStore;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * @param clientIp 실패 횟수를 세는 기준 (이메일 + IP). 이메일만으로 세면 남이 일부러 틀려서 내 계정을 잠글 수 있다
     */
    public LoginResult login(LoginRequest request, String clientIp) {
        RateLimit failureLimit = limits.loginFailure();
        String subject = request.email() + ":" + clientIp;
        // 비교하기 전에 시도를 센다: 동시에 몇 건이 와도 비밀번호 비교는 한도(5번)까지만 한다.
        if (!rateLimiter.tryAttempt(FAILURE_LIMIT_NAME, subject, failureLimit)) {
            throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
        }

        Optional<User> user = findByCredentials(request.email(), request.password());
        if (user.isEmpty()) {
            rateLimiter.recordFailure(FAILURE_LIMIT_NAME, subject, failureLimit);
            throw new BusinessException(AuthErrorCode.LOGIN_FAILED);
        }
        rateLimiter.clearFailures(FAILURE_LIMIT_NAME, subject);

        Long userId = user.get().getId();
        Role role = loginAccountService.liftExpiredSuspensionOrReject(userId);

        // 로그인 한 번에 familyId 하나. 재발급해도 유지되고, 다른 기기에서 로그인하면 바뀐다.
        String familyId = UUID.randomUUID().toString();
        String jti = UUID.randomUUID().toString();
        IssuedToken accessToken = tokenIssuer.issueAccessToken(userId, role, familyId);
        IssuedToken refreshToken = tokenIssuer.issueRefreshToken(userId, familyId, jti);
        // 저장에 실패하면 예외가 그대로 나가 500이 된다. 재발급할 수 없는 토큰을 주고 성공이라고 답하지 않는다.
        refreshTokenStore.replace(userId, familyId, jti);
        // 이전 기기의 실시간 연결을 4004로 끊는다 (specs/world.md). 로그인은 DB 트랜잭션이 없어 커밋 뒤로 미룰 필요가 없다.
        worldFacade.disconnect(userId, WsCloseReason.OTHER_DEVICE_LOGIN);
        return new LoginResult(accessToken, refreshToken);
    }

    /**
     * 이메일과 비밀번호가 모두 맞는 회원. 없는 이메일이어도 BCrypt 비교를 한 번 해서, 응답 시간으로 가입 여부를 알 수 없게 한다.
     *
     * <p>BCrypt는 72바이트까지만 본다. 비교할 때는 넘는 부분을 말없이 잘라서, "맞는 72바이트 비밀번호 + 아무 글자"도 맞다고 답한다. 그래서
     * 넘는 값은 비교하지 않고 실패로 처리한다 (가입도 72바이트까지만 받으므로 맞는 비밀번호일 수 없다).
     */
    private Optional<User> findByCredentials(String email, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > Password.MAX_BYTES) {
            return Optional.empty();
        }
        // 제어 문자(예: NUL)가 든 값은 DB가 조회 자체를 거부하므로 묻지 않는다.
        Optional<User> user =
                STORED_EMAIL.matcher(email).matches() ? userRepository.findByEmail(email) : Optional.empty();
        if (user.isEmpty()) {
            passwordEncoder.matches(password, dummyPasswordHash);
            return Optional.empty();
        }
        return user.filter(found -> found.passwordMatches(password, passwordEncoder));
    }
}

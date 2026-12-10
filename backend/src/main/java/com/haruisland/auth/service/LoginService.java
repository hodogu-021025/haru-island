package com.haruisland.auth.service;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.LoginRequest;
import com.haruisland.auth.dto.Password;
import com.haruisland.auth.dto.SignupRequest;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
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

    /** 저장된 이메일은 모두 이 모양이라, 다른 글자가 든 이메일은 DB를 보지 않아도 없는 이메일이다. */
    private static final Pattern STORED_EMAIL = Pattern.compile(SignupRequest.EMAIL_CHARACTERS);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordAttemptLimiter attemptLimiter;
    private final LoginProcessor loginProcessor;

    /** 없는 이메일일 때 대신 비교할 해시. 실제 해시와 같은 인코더로 만들어 비교에 걸리는 시간을 맞춘다. */
    private final String dummyPasswordHash;

    public LoginService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            PasswordAttemptLimiter attemptLimiter,
            LoginProcessor loginProcessor) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.attemptLimiter = attemptLimiter;
        this.loginProcessor = loginProcessor;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * @param clientIp 실패 횟수를 세는 기준 (이메일 + IP). 이메일만으로 세면 남이 일부러 틀려서 내 계정을 잠글 수 있다
     */
    public LoginResult login(LoginRequest request, String clientIp) {
        // 비교하기 전에 시도를 센다: 동시에 몇 건이 와도 비밀번호 비교는 한도(5번)까지만 한다.
        attemptLimiter.begin(request.email(), clientIp);

        Optional<User> user = findByCredentials(request.email(), request.password());
        if (user.isEmpty()) {
            attemptLimiter.failed(request.email(), clientIp);
            throw new BusinessException(AuthErrorCode.LOGIN_FAILED);
        }
        attemptLimiter.succeeded(request.email(), clientIp);

        return loginProcessor.login(user.get().getId());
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

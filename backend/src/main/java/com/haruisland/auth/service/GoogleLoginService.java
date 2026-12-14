package com.haruisland.auth.service;

import com.haruisland.auth.domain.GoogleIdentity;
import com.haruisland.auth.repository.OAuthSignupTicketStore;
import com.haruisland.common.security.AccountSuspendedException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 구글에서 돌아온 사용자를 로그인시키거나, 처음이면 가입 티켓을 만든다 (specs/auth.md "구글 로그인").
 *
 * <p>구글 사용자는 {@code sub}로만 찾는다. 같은 이메일의 자체 가입 회원이 있어도 찾지 않는다 (자동으로 합치지 않음).
 */
@Service
@RequiredArgsConstructor
public class GoogleLoginService {

    private final GoogleAccountService googleAccountService;
    private final LoginProcessor loginProcessor;
    private final OAuthSignupTicketStore ticketStore;

    /**
     * @throws AccountSuspendedException 연결된 회원이 정지 중
     */
    public GoogleLoginResult loginOrStartSignup(GoogleIdentity identity) {
        Optional<Long> userId = googleAccountService.findUserId(identity.sub());
        if (userId.isPresent()) {
            return new GoogleLoginResult.LoggedIn(loginProcessor.login(userId.get()));
        }
        return new GoogleLoginResult.SignupRequired(ticketStore.save(identity));
    }

    /** 구글 로그인 결과. */
    public sealed interface GoogleLoginResult {

        /** 연결된 회원으로 로그인함. Refresh Token을 쿠키로 주고 프론트 {@code /oauth/callback}으로 보낸다. */
        record LoggedIn(LoginResult login) implements GoogleLoginResult {}

        /** 처음 온 구글 계정. 티켓 ID를 쿠키로 주고 프론트 {@code /oauth/nickname}으로 보낸다. */
        record SignupRequired(String ticketId) implements GoogleLoginResult {}
    }
}

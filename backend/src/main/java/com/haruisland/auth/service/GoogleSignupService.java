package com.haruisland.auth.service;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.GoogleIdentity;
import com.haruisland.auth.repository.OAuthSignupTicketStore;
import com.haruisland.common.error.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 구글 첫 로그인 뒤 닉네임을 받아 가입하고 로그인시킨다 (specs/auth.md "구글 가입").
 *
 * <p>닉네임을 받기 전에는 회원을 만들지 않는다. 같은 구글 계정으로 이미 가입돼 있으면(두 탭에서 동시에 가입, 가입 응답을 받지 못하고 다시
 * 보냄) 새로 만들지 않고 그 회원으로 로그인시킨다.
 */
@Service
@RequiredArgsConstructor
public class GoogleSignupService {

    private final OAuthSignupTicketStore ticketStore;
    private final GoogleAccountService googleAccountService;
    private final LoginProcessor loginProcessor;

    /**
     * @param ticketId {@code oauth_signup} 쿠키의 가입 티켓 ID
     * @throws BusinessException 티켓이 없거나 만료됨 {@code 401 OAUTH_SIGNUP_EXPIRED}, 닉네임이 이미 쓰임 {@code 409
     *     DUPLICATE_NICKNAME} (티켓은 그대로라 다시 입력할 수 있다)
     */
    public LoginResult signUp(String ticketId, String nickname) {
        GoogleIdentity identity =
                ticketStore.find(ticketId).orElseThrow(() -> new BusinessException(AuthErrorCode.OAUTH_SIGNUP_EXPIRED));

        Long userId = googleAccountService.findUserId(identity.sub()).orElseGet(() -> create(identity, nickname));
        LoginResult result = loginProcessor.login(userId);
        // 로그인까지 끝난 뒤에 지운다. 로그인 처리가 실패하면(Redis 장애) 같은 티켓으로 다시 보내 이미 만든 회원으로 로그인할 수 있다.
        ticketStore.delete(ticketId);
        return result;
    }

    /**
     * 동시에 들어온 다른 가입이 먼저 끝났으면 제약 위반(구글 계정, 또는 그 가입이 같은 닉네임을 썼으면 닉네임)으로 이 가입이 취소된다. 그때는
     * 먼저 가입된 회원을 다시 찾아 그 회원으로 로그인시킨다. 정말 다른 사람이 쓰는 닉네임이면 그대로 409.
     */
    private Long create(GoogleIdentity identity, String nickname) {
        try {
            return googleAccountService.create(identity, nickname);
        } catch (RuntimeException e) {
            if (!mayHaveLostRace(e)) {
                throw e;
            }
            return googleAccountService.findUserId(identity.sub()).orElseThrow(() -> e);
        }
    }

    private static boolean mayHaveLostRace(RuntimeException e) {
        return e instanceof GoogleAccountService.GoogleAccountAlreadyLinkedException
                || (e instanceof BusinessException business
                        && business.getErrorCode() == AuthErrorCode.DUPLICATE_NICKNAME);
    }
}

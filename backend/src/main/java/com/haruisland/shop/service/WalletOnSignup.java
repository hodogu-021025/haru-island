package com.haruisland.shop.service;

import com.haruisland.auth.UserSignedUpEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 회원가입 이벤트를 받아 그 회원의 지갑을 잔액 0으로 만든다.
 *
 * <p>{@code @EventListener}라서 가입과 같은 트랜잭션에서 바로 실행된다. 여기서 예외가 나면 가입도 취소되므로, 지갑 없는 회원이 생기지
 * 않는다. 커밋 뒤에 실행하는 {@code @TransactionalEventListener}는 쓰지 않는다 (specs/users.md).
 */
@Component
@RequiredArgsConstructor
class WalletOnSignup {

    private final WalletService walletService;

    @EventListener
    void createWallet(UserSignedUpEvent event) {
        walletService.createWallet(event.userId());
    }
}

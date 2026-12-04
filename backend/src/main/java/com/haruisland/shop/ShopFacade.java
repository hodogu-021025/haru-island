package com.haruisland.shop;

import com.haruisland.shop.service.WalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 다른 기능이 상점 기능을 쓸 때 부르는 유일한 입구.
 *
 * <p>지갑은 가입 이벤트({@code UserSignedUpEvent})를 받는 {@code WalletOnSignup}이 만든다. 가입 코드가 상점 기능을 직접 부르지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ShopFacade {

    private final WalletService walletService;

    /**
     * 탈퇴하는 회원의 상점 데이터를 지운다. 지금은 지갑만 지우고, 보유 아이템(user_items)이 생기면 함께 지운다.
     *
     * <p><b>탈퇴 처리와 같은 트랜잭션 안에서 불러야 한다.</b> 회원을 탈퇴 상태로 바꾸는 {@code @Transactional} 서비스 메서드 안에서 부른다.
     * 트랜잭션 밖에서 부르면 {@code IllegalTransactionStateException}이 난다. 탈퇴가 롤백되면 지갑 삭제도 함께 취소된다.
     *
     * <p>지갑이 없으면 아무것도 하지 않으므로 여러 번 불러도 된다. 남은 재화는 돌려주지 않는다.
     *
     * @param userId 탈퇴하는 회원의 id
     */
    public void deleteUserData(Long userId) {
        walletService.deleteWallet(userId);
    }
}

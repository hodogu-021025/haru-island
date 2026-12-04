package com.haruisland.shop.service;

import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository walletRepository;

    /**
     * 빈 지갑을 만든다. 가입 이벤트 리스너(WalletOnSignup)가 부른다. 회원 생성과 같은 트랜잭션이어야 하므로 이미 열린 트랜잭션 안에서만 부를
     * 수 있다 (MANDATORY).
     *
     * <p>같은 회원에게 두 번 부르면 wallets 기본 키 위반으로 실패하고(기존 잔액은 그대로), 가입 트랜잭션 전체가 롤백된다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createWallet(Long userId) {
        walletRepository.saveAndFlush(Wallet.emptyFor(userId));
    }

    /**
     * 탈퇴하는 회원의 지갑을 지운다. 탈퇴 처리와 같은 트랜잭션이어야 하므로 이미 열린 트랜잭션 안에서만 부를 수 있다 (MANDATORY).
     *
     * <p>지갑이 없으면 아무것도 하지 않는다. 남은 재화는 돌려주지 않는다 (specs/shop.md: 탈퇴한 회원은 환불할 재화가 없음).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteWallet(Long userId) {
        walletRepository.deleteById(userId);
        // 탈퇴 처리의 다음 단계가 SQL로 조회해도 지워진 상태가 보이게 바로 DB에 보낸다.
        walletRepository.flush();
    }
}

package com.haruisland.shop.service;

import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.dto.LedgerEntryResponse;
import com.haruisland.shop.dto.WalletResponse;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository walletRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;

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
     * 탈퇴 정리를 시작하기 전에 지갑 행을 잠근다 (없으면 아무것도 하지 않음). 구매·충전·지급은 지갑을 먼저 잠그므로, 진행 중인 요청이 끝난 뒤에 보유 아이템과
     * 지갑을 지우게 된다. 잠그지 않고 보유 아이템부터 지우면 그사이 커밋된 구매의 아이템이 탈퇴한 회원에게 남는다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockWallet(Long userId) {
        walletRepository.findByUserIdForUpdate(userId);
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

    /** 그 회원의 잔액. 지갑이 없으면 0 ({@code ShopFacade.balanceOf}). */
    @Transactional(readOnly = true)
    public long balanceOf(Long userId) {
        return walletRepository.findById(userId).map(Wallet::getBalance).orElse(0L);
    }

    /** 내 잔액과 최근 재화 내역을 같은 시점의 값으로 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WalletResponse getMyWallet(Long userId) {
        // 가입 때 지갑이 함께 만들어지므로 없으면 데이터가 잘못된 것이다.
        Wallet wallet =
                walletRepository.findById(userId).orElseThrow(() -> new IllegalStateException("지갑이 없는 회원: " + userId));
        return new WalletResponse(
                wallet.getBalance(),
                currencyLedgerRepository.findTop20ByUserIdOrderByIdDesc(userId).stream()
                        .map(LedgerEntryResponse::from)
                        .toList());
    }
}

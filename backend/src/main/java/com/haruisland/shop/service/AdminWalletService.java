package com.haruisland.shop.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.dto.AdminWalletResponse;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 재화 지급·회수 (specs/shop.md "환불과 관리자 지급"). 한 트랜잭션에서 지갑 행 잠금 → 잔액 변경 → 조치 이력 → 재화 내역(조치 id와 이음).
 *
 * <p>지갑만 잠그므로 결제 → 지갑 순서로 잠그는 환불·충전과 교착되지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AdminWalletService {

    private final WalletRepository walletRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;
    private final AdminFacade adminFacade;

    /**
     * 재화를 넣어 준다 (ADMIN_GRANT 내역, CURRENCY_GRANT 조치).
     *
     * @throws BusinessException 없는 회원이거나 탈퇴해 지갑이 없으면 {@code 404 NOT_FOUND}
     */
    @Transactional
    public AdminWalletResponse grant(Long adminId, Long userId, long amount, String reason) {
        Wallet wallet = lockWallet(userId);
        wallet.charge(amount);
        Long actionId =
                adminFacade.recordAction(adminId, AdminActionType.CURRENCY_GRANT, AdminTargetType.USER, userId, reason);
        currencyLedgerRepository.save(CurrencyLedger.adminGrant(userId, amount, actionId));
        return new AdminWalletResponse(userId, wallet.getBalance());
    }

    /**
     * 재화를 거둬 간다 (ADMIN_REVOKE 내역, CURRENCY_REVOKE 조치). 잔액보다 많이 거두지 않는다: 잔액만큼만 거두면 관리자가 적은 수량과 실제로 거둔
     * 수량이 달라지므로, 거절하고 지금 잔액을 알려 준다.
     *
     * @throws BusinessException 없는 회원이거나 탈퇴해 지갑이 없으면 {@code 404 NOT_FOUND}. 잔액보다 많으면 {@code 409
     *     INSUFFICIENT_BALANCE}
     */
    @Transactional
    public AdminWalletResponse revoke(Long adminId, Long userId, long amount, String reason) {
        Wallet wallet = lockWallet(userId);
        if (!wallet.canAfford(amount)) {
            throw new BusinessException(
                    ShopErrorCode.INSUFFICIENT_BALANCE, "잔액(" + wallet.getBalance() + ")보다 많이 회수할 수 없습니다");
        }
        wallet.spend(amount);
        Long actionId = adminFacade.recordAction(
                adminId, AdminActionType.CURRENCY_REVOKE, AdminTargetType.USER, userId, reason);
        currencyLedgerRepository.save(CurrencyLedger.adminRevoke(userId, amount, actionId));
        return new AdminWalletResponse(userId, wallet.getBalance());
    }

    private Wallet lockWallet(Long userId) {
        return walletRepository
                .findByUserIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "회원을 찾을 수 없습니다"));
    }
}

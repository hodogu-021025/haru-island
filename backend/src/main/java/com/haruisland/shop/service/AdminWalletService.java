package com.haruisland.shop.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminErrorCode;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.dto.AdminLedgerEntryResponse;
import com.haruisland.shop.dto.AdminWalletDetailResponse;
import com.haruisland.shop.dto.AdminWalletResponse;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.WalletAdjustmentRequests;
import com.haruisland.shop.repository.WalletRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 회원 재화 보기와 지급·회수 (specs/shop.md "환불과 관리자 지급"). 지급·회수는 한 트랜잭션에서 지갑 행 잠금 → 잔액 변경 → 조치 이력 →
 * 재화 내역(조치 id와 이음).
 *
 * <p>지갑만 잠그므로 결제 → 지갑 순서로 잠그는 환불·충전과 교착되지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AdminWalletService {

    private final WalletRepository walletRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;
    private final AdminFacade adminFacade;
    private final WalletAdjustmentRequests adjustmentRequests;

    /**
     * 재화를 넣어 준다 (ADMIN_GRANT 내역, CURRENCY_GRANT 조치).
     *
     * @throws BusinessException 자기 계정이면 {@code 403 ADMIN_TARGET_FORBIDDEN}. 없는 회원이거나 탈퇴해 지갑이 없으면 {@code 404
     *     NOT_FOUND}
     */
    @Transactional
    public AdminWalletResponse grant(Long adminId, Long userId, long amount, String reason, UUID requestId) {
        rejectSelf(adminId, userId);
        Wallet wallet = lockWallet(userId);
        if (isReplay(adminId, requestId, userId, amount, reason)) {
            return new AdminWalletResponse(userId, wallet.getBalance(), true);
        }
        wallet.charge(amount);
        Long actionId =
                adminFacade.recordAction(adminId, AdminActionType.CURRENCY_GRANT, AdminTargetType.USER, userId, reason);
        currencyLedgerRepository.save(CurrencyLedger.adminGrant(userId, amount, actionId));
        return new AdminWalletResponse(userId, wallet.getBalance(), false);
    }

    /**
     * 재화를 거둬 간다 (ADMIN_REVOKE 내역, CURRENCY_REVOKE 조치). 잔액보다 많이 거두지 않는다: 잔액만큼만 거두면 관리자가 적은 수량과 실제로 거둔
     * 수량이 달라지므로, 거절하고 지금 잔액을 알려 준다.
     *
     * @throws BusinessException 자기 계정이면 {@code 403 ADMIN_TARGET_FORBIDDEN}. 없는 회원이거나 탈퇴해 지갑이 없으면 {@code 404
     *     NOT_FOUND}. 잔액보다 많으면 {@code 409 INSUFFICIENT_BALANCE}
     */
    @Transactional
    public AdminWalletResponse revoke(Long adminId, Long userId, long amount, String reason, UUID requestId) {
        rejectSelf(adminId, userId);
        Wallet wallet = lockWallet(userId);
        if (isReplay(adminId, requestId, userId, -amount, reason)) {
            return new AdminWalletResponse(userId, wallet.getBalance(), true);
        }
        if (!wallet.canAfford(amount)) {
            throw new BusinessException(
                    ShopErrorCode.INSUFFICIENT_BALANCE, "잔액(" + wallet.getBalance() + ")보다 많이 회수할 수 없습니다");
        }
        wallet.spend(amount);
        Long actionId = adminFacade.recordAction(
                adminId, AdminActionType.CURRENCY_REVOKE, AdminTargetType.USER, userId, reason);
        currencyLedgerRepository.save(CurrencyLedger.adminRevoke(userId, amount, actionId));
        return new AdminWalletResponse(userId, wallet.getBalance(), false);
    }

    /**
     * 회원의 잔액과 재화 내역을 최근 것부터 {@code size}개 준다. 다음 쪽은 받은 마지막 내역 id를 {@code before}로 넘긴다.
     *
     * <p>잔액과 내역을 같은 시점의 스냅숏으로 읽는다 ({@code REPEATABLE_READ}). 기본(READ COMMITTED)이면 두 조회 사이에 커밋된 지급이 내역에만
     * 보이거나 잔액에만 보여서, 화면의 잔액과 내역 합이 어긋날 수 있다.
     *
     * @throws BusinessException 없는 회원이거나 탈퇴해 지갑이 없으면 {@code 404 NOT_FOUND}
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminWalletDetailResponse detail(Long userId, Long before, int size) {
        Wallet wallet = walletRepository
                .findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "회원을 찾을 수 없습니다"));
        Limit limit = Limit.of(size + 1);
        List<CurrencyLedger> rows = before == null
                ? currencyLedgerRepository.findByUserIdOrderByIdDesc(userId, limit)
                : currencyLedgerRepository.findByUserIdAndIdLessThanOrderByIdDesc(userId, before, limit);
        boolean hasMore = rows.size() > size;
        List<AdminLedgerEntryResponse> entries = (hasMore ? rows.subList(0, size) : rows)
                .stream().map(AdminLedgerEntryResponse::from).toList();
        return new AdminWalletDetailResponse(userId, wallet.getBalance(), entries, hasMore);
    }

    /**
     * 관리자는 자기 계정에 재화를 지급·회수할 수 없다 (정지·경고의 "관리자 보호"와 같은 코드). 조치 이력에는 남지만, 스스로 재화를 만들어 쓰는 일을 처음부터
     * 막는다. 다른 관리자 계정은 막지 않는다 (테스트용 지급처럼 필요할 수 있음).
     */
    private static void rejectSelf(Long adminId, Long userId) {
        if (Objects.equals(adminId, userId)) {
            throw new BusinessException(AdminErrorCode.ADMIN_TARGET_FORBIDDEN, "자기 계정에는 재화를 지급하거나 회수할 수 없습니다");
        }
    }

    private boolean isReplay(Long adminId, UUID requestId, Long userId, long amount, String reason) {
        if (requestId == null || adjustmentRequests.insert(adminId, requestId, userId, amount, reason)) {
            return false;
        }
        if (!adjustmentRequests.matches(adminId, requestId, userId, amount, reason)) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "같은 요청 번호에 다른 지급·회수 내용이 들어 있습니다");
        }
        return true;
    }

    private Wallet lockWallet(Long userId) {
        return walletRepository
                .findByUserIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "회원을 찾을 수 없습니다"));
    }
}

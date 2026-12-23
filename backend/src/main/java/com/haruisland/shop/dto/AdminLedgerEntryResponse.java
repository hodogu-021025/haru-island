package com.haruisland.shop.dto;

import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.LedgerReason;
import java.time.Instant;

/**
 * 관리자가 보는 재화 내역 한 줄. 사용자용({@link LedgerEntryResponse})과 달리 관련 결제·조치 id도 준다 (결제 목록·조치 이력으로 이어 보기).
 *
 * @param amount 변화량. 충전·지급은 +, 구매·회수는 -
 * @param paymentId 관련 결제 (충전, 환불, 환불 되돌림)
 * @param itemId 산 아이템이나 뽑아서 나온 것 (구매, 뽑기)
 * @param adminActionId 관련 조치 (관리자 지급·회수)
 */
public record AdminLedgerEntryResponse(
        Long id, long amount, LedgerReason reason, Long paymentId, Long itemId, Long adminActionId, Instant createdAt) {

    public static AdminLedgerEntryResponse from(CurrencyLedger ledger) {
        return new AdminLedgerEntryResponse(
                ledger.getId(),
                ledger.getAmount(),
                ledger.getReason(),
                ledger.getPaymentId(),
                ledger.getItemId(),
                ledger.getAdminActionId(),
                ledger.getCreatedAt());
    }
}

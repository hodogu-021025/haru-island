package com.haruisland.shop.dto;

import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.LedgerReason;
import java.time.Instant;

/**
 * 재화 내역 한 줄.
 *
 * @param amount 변화량. 충전·지급은 +, 구매·회수는 -
 * @param itemId 산 아이템이나 뽑아서 나온 것 (구매·뽑기가 아니면 null)
 */
public record LedgerEntryResponse(Long id, long amount, LedgerReason reason, Long itemId, Instant createdAt) {

    public static LedgerEntryResponse from(CurrencyLedger ledger) {
        return new LedgerEntryResponse(
                ledger.getId(), ledger.getAmount(), ledger.getReason(), ledger.getItemId(), ledger.getCreatedAt());
    }
}

package com.haruisland.shop.dto;

import java.util.List;

/**
 * 관리자가 보는 회원 지갑.
 *
 * @param balance 지금 잔액
 * @param entries 재화 내역, 최근 것부터. 다음 쪽은 마지막 항목의 id를 {@code before}로 넘겨 받는다
 */
public record AdminWalletDetailResponse(
        Long userId, long balance, List<AdminLedgerEntryResponse> entries, boolean hasMore) {}

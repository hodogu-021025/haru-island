package com.haruisland.shop.dto;

import java.util.List;

/**
 * 내 지갑.
 *
 * @param balance 남은 재화
 * @param recentEntries 최근 재화 내역 20개 (최신순)
 */
public record WalletResponse(long balance, List<LedgerEntryResponse> recentEntries) {}

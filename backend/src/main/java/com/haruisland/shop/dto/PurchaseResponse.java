package com.haruisland.shop.dto;

/**
 * 아이템 구매 결과.
 *
 * @param itemId 산 아이템
 * @param balance 구매 후 남은 재화
 */
public record PurchaseResponse(Long itemId, long balance) {}

package com.haruisland.shop.dto;

/**
 * 관리자가 재화를 지급·회수한 결과.
 *
 * @param balance 바뀐 뒤 잔액
 */
public record AdminWalletResponse(Long userId, long balance) {}

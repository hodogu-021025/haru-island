package com.haruisland.shop.dto;

/**
 * 관리자가 재화를 지급·회수한 결과.
 *
 * @param balance 요청 처리 후 현재 잔액
 * @param replayed 이미 반영된 요청을 다시 받은 경우 true
 */
public record AdminWalletResponse(Long userId, long balance, boolean replayed) {}

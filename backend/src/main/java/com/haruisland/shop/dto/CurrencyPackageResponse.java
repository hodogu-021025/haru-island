package com.haruisland.shop.dto;

import com.haruisland.shop.domain.CurrencyPackage;

/**
 * 재화 충전 패키지.
 *
 * @param currencyAmount 지갑에 들어오는 재화 수량
 * @param price 결제 금액 (원)
 */
public record CurrencyPackageResponse(Long id, String name, long currencyAmount, long price) {

    public static CurrencyPackageResponse from(CurrencyPackage currencyPackage) {
        return new CurrencyPackageResponse(
                currencyPackage.getId(),
                currencyPackage.getName(),
                currencyPackage.getCurrencyAmount(),
                currencyPackage.getPrice());
    }
}

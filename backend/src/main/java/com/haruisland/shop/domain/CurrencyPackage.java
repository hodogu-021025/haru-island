package com.haruisland.shop.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 재화 충전 패키지. 판매 목록은 마이그레이션 파일로 관리하고, 앱에서는 읽기만 한다. */
@Entity
@Table(name = "currency_packages")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CurrencyPackage extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    /** 지갑에 들어오는 재화 수량. */
    @Column(name = "currency_amount", nullable = false)
    private long currencyAmount;

    /** 결제 금액 (원). */
    @Column(nullable = false)
    private long price;

    @Column(name = "on_sale", nullable = false)
    private boolean onSale;
}

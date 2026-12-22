package com.haruisland.shop.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 재화로 사는 아이템. 판매 목록은 마이그레이션 파일로 관리하고, 앱에서는 읽기만 한다. */
@Entity
@Table(name = "items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Item extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ItemType type;

    /** 가격 (재화). */
    @Column(nullable = false)
    private long price;

    /** 테마는 프론트에 정의한 색 묶음 이름(예: sunset), 아바타·섬 꾸미기는 모델·이미지 경로, 캐릭터·펫은 3D 모델 이름. */
    @Column(name = "asset_key", nullable = false, length = 100)
    private String assetKey;

    @Column(name = "on_sale", nullable = false)
    private boolean onSale;
}

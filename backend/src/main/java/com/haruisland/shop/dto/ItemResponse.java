package com.haruisland.shop.dto;

import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.ItemType;

/**
 * 상점의 아이템 한 개.
 *
 * @param price 가격 (재화)
 * @param assetKey 테마는 색 묶음 이름(예: sunset), 아바타·섬 꾸미기는 모델·이미지 경로
 * @param owned 로그인한 회원이 이미 가졌는지
 */
public record ItemResponse(Long id, String name, ItemType type, long price, String assetKey, boolean owned) {

    public static ItemResponse of(Item item, boolean owned) {
        return new ItemResponse(
                item.getId(), item.getName(), item.getType(), item.getPrice(), item.getAssetKey(), owned);
    }
}

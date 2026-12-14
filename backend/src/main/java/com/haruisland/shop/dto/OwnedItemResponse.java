package com.haruisland.shop.dto;

import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.ItemType;
import com.haruisland.shop.domain.UserItem;
import java.time.Instant;

/**
 * 내가 가진 아이템 한 개.
 *
 * @param itemId 아이템 id. 섬 테마 적용 요청의 {@code itemId}로 그대로 쓴다
 * @param assetKey 테마는 색 묶음 이름(예: sunset), 아바타·섬 꾸미기는 모델·이미지 경로
 * @param purchasedAt 산 시각
 */
public record OwnedItemResponse(Long itemId, String name, ItemType type, String assetKey, Instant purchasedAt) {

    public static OwnedItemResponse of(UserItem userItem, Item item) {
        return new OwnedItemResponse(
                item.getId(), item.getName(), item.getType(), item.getAssetKey(), userItem.getCreatedAt());
    }
}

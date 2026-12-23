package com.haruisland.shop.dto;

import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.ItemType;

/**
 * 뽑기 결과.
 *
 * @param assetKey 나온 3D 모델 이름. 아바타 바꾸기({@code PUT /api/me/avatar})에 그대로 쓴다
 * @param balance 뽑은 뒤 남은 재화
 */
public record DrawResponse(Long itemId, ItemType type, String name, String assetKey, long balance) {

    public static DrawResponse of(Item item, long balance) {
        return new DrawResponse(item.getId(), item.getType(), item.getName(), item.getAssetKey(), balance);
    }
}

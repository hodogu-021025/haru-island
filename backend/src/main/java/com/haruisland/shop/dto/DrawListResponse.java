package com.haruisland.shop.dto;

import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.ItemType;
import java.util.List;

/**
 * 뽑기에서 나오는 캐릭터·펫 전부.
 *
 * @param price 한 번 뽑는 값 (재화)
 */
public record DrawListResponse(long price, List<DrawItem> items) {

    /**
     * @param assetKey 3D 모델 이름
     * @param owned 로그인한 회원이 이미 가졌는지. 가진 것은 다시 나오지 않는다
     */
    public record DrawItem(Long itemId, ItemType type, String name, String assetKey, boolean owned) {

        public static DrawItem of(Item item, boolean owned) {
            return new DrawItem(item.getId(), item.getType(), item.getName(), item.getAssetKey(), owned);
        }
    }
}

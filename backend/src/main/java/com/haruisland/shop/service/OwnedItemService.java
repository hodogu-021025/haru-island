package com.haruisland.shop.service;

import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.UserItem;
import com.haruisland.shop.dto.OwnedItemListResponse;
import com.haruisland.shop.dto.OwnedItemResponse;
import com.haruisland.shop.repository.ItemRepository;
import com.haruisland.shop.repository.UserItemRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 회원이 가진 아이템(user_items). 착용·적용도 나중에 여기에 붙인다. */
@Service
@RequiredArgsConstructor
public class OwnedItemService {

    private final UserItemRepository userItemRepository;
    private final ItemRepository itemRepository;

    /**
     * 내가 가진 아이템 전부, 최근에 산 것부터. 한 번 산 아이템은 계속 가지므로 판매를 끝낸 아이템도 보여 준다.
     *
     * <p>단건 아이템이라 판매 아이템 수보다 많아질 수 없어서 쪽을 나누지 않는다. 보유 기록과 아이템을 한 번씩만 읽는다.
     */
    @Transactional(readOnly = true)
    public OwnedItemListResponse listMine(Long userId) {
        List<UserItem> owned = userItemRepository.findByUserIdOrderByIdDesc(userId);
        Map<Long, Item> items = itemRepository
                .findAllById(owned.stream().map(UserItem::getItemId).toList())
                .stream()
                .collect(Collectors.toMap(Item::getId, Function.identity()));
        return new OwnedItemListResponse(owned.stream()
                .map(userItem -> OwnedItemResponse.of(userItem, items.get(userItem.getItemId())))
                .toList());
    }

    /**
     * 탈퇴하는 회원의 보유 아이템을 모두 지운다. 탈퇴 처리와 같은 트랜잭션이어야 하므로 이미 열린 트랜잭션 안에서만 부를 수 있다 (MANDATORY).
     *
     * <p>가진 아이템이 없으면 아무것도 하지 않는다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteOwnedItems(Long userId) {
        userItemRepository.deleteByUserId(userId);
    }

    /** 그 회원이 그 섬 테마를 가졌는지. 없는 아이템, 테마가 아닌 아이템, 사지 않은 테마는 모두 false. */
    @Transactional(readOnly = true)
    public boolean ownsTheme(Long userId, Long themeItemId) {
        return userItemRepository.ownsTheme(userId, themeItemId);
    }

    /** 그 회원이 그 이름의 캐릭터나 펫을 뽑아 가졌는지. */
    @Transactional(readOnly = true)
    public boolean ownsAvatarItem(Long userId, String assetKey) {
        return userItemRepository.ownsAvatarItem(userId, assetKey);
    }
}

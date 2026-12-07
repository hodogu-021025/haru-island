package com.haruisland.shop.service;

import com.haruisland.shop.repository.UserItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 회원이 가진 아이템(user_items). 내 아이템 조회와 착용·적용도 나중에 여기에 붙인다. */
@Service
@RequiredArgsConstructor
public class OwnedItemService {

    private final UserItemRepository userItemRepository;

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
}

package com.haruisland.island.service;

import com.haruisland.auth.UserSignedUpEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 회원가입 이벤트를 받아 그 회원의 내 섬("{닉네임}의 섬")을 만들고 섬장으로 넣는다.
 *
 * <p>{@code @EventListener}라서 가입과 같은 트랜잭션에서 바로 실행된다. 여기서 예외가 나면 가입도 취소되므로, 내 섬 없는 회원이 생기지
 * 않는다. 커밋 뒤에 실행하는 {@code @TransactionalEventListener}는 쓰지 않는다 (specs/users.md).
 */
@Component
@RequiredArgsConstructor
class IslandOnSignup {

    private final IslandService islandService;

    @EventListener
    void createMyIsland(UserSignedUpEvent event) {
        islandService.createMyIsland(event.userId(), event.nickname());
    }
}

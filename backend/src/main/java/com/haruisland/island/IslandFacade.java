package com.haruisland.island;

import com.haruisland.island.service.IslandService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 다른 기능이 섬 기능을 쓸 때 부르는 유일한 입구.
 *
 * <p>내 섬은 가입 이벤트({@code UserSignedUpEvent})를 받는 {@code IslandOnSignup}이 만든다. 가입 코드가 섬 기능을 직접 부르지 않는다.
 */
@Component
@RequiredArgsConstructor
public class IslandFacade {

    private final IslandService islandService;

    /**
     * 그 섬의 멤버(섬장 포함)인지 확인한다. 섬 멤버 확인은 이 메서드 하나로만 한다.
     *
     * <p>섬에 속한 데이터를 다루는 서비스 메서드는 맨 먼저 이것을 부른다. 멤버가 아니거나 없는 섬이면 {@code 403 NOT_ISLAND_MEMBER}
     * {@code BusinessException}을 던진다.
     */
    public void requireMember(Long islandId, Long userId) {
        islandService.requireMember(islandId, userId);
    }
}

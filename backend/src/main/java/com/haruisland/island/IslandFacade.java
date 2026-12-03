package com.haruisland.island;

import com.haruisland.island.service.IslandService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 섬 기능을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class IslandFacade {

    private final IslandService islandService;

    /**
     * 회원가입 때 내 섬을 만든다. 이름은 "{닉네임}의 섬"이고, 가입한 사람이 섬장(OWNER)으로 들어간다.
     *
     * <p><b>회원 생성과 같은 트랜잭션 안에서 불러야 한다.</b> 자체 가입·구글 가입 모두 회원을 저장하는 {@code @Transactional} 서비스
     * 메서드 안에서 부른다. 트랜잭션 밖에서 부르면 {@code IllegalTransactionStateException}이 난다. 섬 생성이 실패하면 회원 생성도 함께
     * 롤백된다.
     *
     * @param userId 방금 만든 회원의 id
     * @param nickname 그 회원의 닉네임 (섬 이름에 쓴다)
     * @return 만든 섬의 id
     */
    public Long createMyIsland(Long userId, String nickname) {
        return islandService.createMyIsland(userId, nickname);
    }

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

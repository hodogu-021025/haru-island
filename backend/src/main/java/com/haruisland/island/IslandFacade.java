package com.haruisland.island;

import com.haruisland.island.service.IslandService;
import java.util.Set;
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

    /**
     * 그 섬의 섬장인지. 멤버 확인은 하지 않으므로 {@link #requireMember}를 먼저 부른 뒤에 쓴다. 없는 섬이면 false.
     *
     * <p>예: 일정·여행은 작성자 말고 섬장도 지울 수 있다.
     */
    public boolean isOwner(Long islandId, Long userId) {
        return islandService.isOwner(islandId, userId);
    }

    /**
     * 지금 그 섬에 속한 회원 id (섬장 포함). 멤버 확인은 하지 않으므로 {@link #requireMember}를 먼저 부른 뒤에 쓴다.
     *
     * <p>예: 일정 작성자가 섬을 나갔으면 "나간 섬원"으로 보여 준다.
     */
    public Set<Long> memberIds(Long islandId) {
        return islandService.memberIds(islandId);
    }

    /**
     * 그 회원이 지금 속한 섬 수 (섬장인 내 섬 포함, 나간 섬 제외). 0~2. 행을 읽지 않고 센다.
     *
     * <p>예: 관리자 회원 상세의 "속한 섬 수".
     */
    public long countIslandsOf(Long userId) {
        return islandService.countIslandsOf(userId);
    }

    /** 전체 섬 수. 예: 관리자 대시보드 통계. */
    public long countIslands() {
        return islandService.countIslands();
    }
}

package com.haruisland.island;

import com.haruisland.island.service.IslandService;
import com.haruisland.island.service.IslandWithdrawalService;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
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
    private final IslandWithdrawalService withdrawalService;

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
     * 그 섬의 멤버(섬장 포함)인지 true/false로 알려 준다. 없는 섬이거나 번호가 null이면 false이고, 예외를 던지지 않는다.
     *
     * <p>섬 데이터를 막는 확인은 {@link #requireMember}(403)로 한다. 이것은 멤버가 아닐 때 403이 아닌 다른 응답을 줘야 하는 곳에서만
     * 쓴다. 예: 채팅 메시지 신고는 다른 섬 메시지를 신고하면 그 메시지가 있는지 알 수 없게 {@code 404 NOT_FOUND}로 답한다.
     */
    public boolean isMember(Long islandId, Long userId) {
        return islandService.isMember(islandId, userId);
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

    /**
     * 그 섬에 지금 적용한 테마의 이름 (상점 테마 코드, 예: {@code sunset}). 기본 테마거나 없는 섬이면 null. 멤버 확인은 하지 않으므로
     * {@link #requireMember}를 먼저 부른 뒤에 쓴다.
     *
     * <p>예: 섬 입장 스냅샷의 {@code theme}. 바뀔 때는 {@link IslandThemeChangedEvent}의 {@code themeName}을 쓴다.
     */
    public String themeName(Long islandId) {
        return islandService.themeName(islandId);
    }

    /**
     * 그 회원이 섬장인 내 섬의 이름과 섬원 수 (섬장 제외). 내 섬이 없으면 비어 있다 (탈퇴한 회원 등).
     *
     * <p>예: 회원 탈퇴 경고 화면이 "내 섬 '민수의 섬'이 삭제되고 섬원 2명이 나가게 됩니다"를 실제 값으로 보여 줄 때.
     */
    public Optional<OwnedIsland> findOwnedIsland(Long userId) {
        return islandService.findOwnedIsland(userId);
    }

    /** 전체 섬 수. 예: 관리자 대시보드 통계. */
    public long countIslands() {
        return islandService.countIslands();
    }

    /**
     * 섬 번호 → 섬 이름. 없는(지워진) 섬은 결과에 없다. 여러 섬을 한 번에 읽는다. 멤버 확인은 하지 않는다.
     *
     * <p>예: 관리자 "현재 접속자"가 사람마다 들어가 있는 섬의 이름을 보여 줄 때 (specs/admin.md).
     */
    public Map<Long, String> islandNames(Collection<Long> islandIds) {
        return islandService.islandNames(islandIds);
    }

    /**
     * 탈퇴하는 회원의 섬 데이터를 지운다: 섬원으로 속한 섬에서 나가고, 내 섬(소속·초대·링크·일정·여행·채팅 포함)을 지우고, 받은 대기 중 초대를
     * 취소한다. 내 섬의 섬원은 각자 "혼자" 상태로 돌아간다.
     *
     * <p><b>탈퇴 처리와 같은 트랜잭션 안에서 불러야 한다.</b> 트랜잭션 밖에서 부르면 {@code IllegalTransactionStateException}이 난다.
     * 탈퇴가 롤백되면 삭제도 함께 취소된다. 빠진 사람마다 {@link IslandMemberRemovedEvent}를 발행하므로, 그 섬에 들어가 있던 섬원의 연결은 커밋
     * 뒤에 실시간 기능이 정리한다.
     *
     * <p>지울 것이 없으면 아무것도 하지 않으므로 여러 번 불러도 된다.
     *
     * @param userId 탈퇴하는 회원의 id
     */
    public void deleteUserData(Long userId) {
        withdrawalService.deleteUserData(userId);
    }
}

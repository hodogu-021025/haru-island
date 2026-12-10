package com.haruisland.auth;

import com.haruisland.auth.service.MeService;
import com.haruisland.auth.service.SuspensionService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 로그인 기능(회원)을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class AuthFacade {

    private final MeService meService;
    private final SuspensionService suspensionService;

    /**
     * 그 회원이 고른 아바타 캐릭터와 펫. 예: world가 섬 입장 때 읽어 입장 스냅샷과 JOIN에 넣는다.
     *
     * <p>없는 회원이면 기본 캐릭터와 펫 없음을 준다. 입장 처리가 회원 조회 실패로 멈추지 않게 하기 위해서다 (로그인한 회원만 부르므로 실제로는
     * 생기지 않는다).
     */
    public AvatarLook findAvatar(Long userId) {
        return meService.findAvatar(userId);
    }

    /**
     * 회원을 정지한다 (specs/admin.md "정지"). 이미 정지 중이면 기한을 새 값으로 바꾼다. 관리자 보호(관리자는 정지할 수 없음)와 사유 확인은
     * 부르는 쪽이 먼저 한다.
     *
     * <p>DB({@code users.status = SUSPENDED}, {@code suspended_until})만 바꾸고 {@link MemberSuspendedEvent}를 발행한다. 부르는 쪽
     * 트랜잭션에 합류하고, 그 트랜잭션이 커밋된 뒤에 로그인 기능이 Refresh Token 삭제, Redis {@code suspended:{userId}} 기록, 접속 중이면
     * close 4007 {@code ACCOUNT_SUSPENDED}를 한다. 롤백되면 아무 일도 일어나지 않는다.
     *
     * <p>예: {@code authFacade.suspend(memberId, appTime.now().plus(Duration.ofDays(7)));}
     *
     * @param until 정지 기한. 기한 없는 정지면 null
     * @throws com.haruisland.common.error.BusinessException {@code 404 NOT_FOUND}(없는 회원), {@code 409
     *     MEMBER_WITHDRAWN}(탈퇴한 회원). 잡지 않고 그대로 두면 그 응답이 된다
     * @throws IllegalArgumentException 기한이 지금이거나 지난 시각 (부르는 쪽이 요청을 검증해 막는다)
     */
    public void suspend(Long userId, Instant until) {
        suspensionService.suspend(userId, until);
    }

    /**
     * 회원의 정지를 푼다 (specs/admin.md "정지 해제"). {@code status = ACTIVE}로 바꾸고 {@code suspended_until}을 비운 뒤, 커밋되면 Redis
     * {@code suspended:{userId}}를 지운다 ({@link MemberUnsuspendedEvent}). 정지 중이 아니면 DB는 그대로이고 오류도 아니다.
     *
     * @throws com.haruisland.common.error.BusinessException {@code 404 NOT_FOUND}(없는 회원), {@code 409
     *     MEMBER_WITHDRAWN}(탈퇴한 회원). 잡지 않고 그대로 두면 그 응답이 된다
     */
    public void unsuspend(Long userId) {
        suspensionService.unsuspend(userId);
    }
}

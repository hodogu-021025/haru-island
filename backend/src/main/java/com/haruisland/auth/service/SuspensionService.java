package com.haruisland.auth.service;

import com.haruisland.auth.MemberSuspendedEvent;
import com.haruisland.auth.MemberUnsuspendedEvent;
import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 정지·정지 해제 (specs/admin.md "정지", specs/auth.md "관리자 정지·해제"). 관리자 기능이 {@code AuthFacade}로 부른다.
 *
 * <p>DB만 바꾸고 이벤트를 발행한다. Redis 표시, Refresh Token 삭제, 실시간 연결 끊기는 커밋 뒤에 {@link SuspensionListener}가 한다
 * (CONVENTIONS.md "커밋 뒤에 실행할 일"). 부르는 쪽 트랜잭션에 합류하므로, 관리자 쪽이 조치 이력을 남기다 롤백되면 정지도 뒤따르는 처리도 없던
 * 일이 된다.
 */
@Service
@RequiredArgsConstructor
public class SuspensionService {

    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AppTime appTime;

    /**
     * @param until 정지 기한. 기한 없는 정지면 null
     * @throws BusinessException {@code 404 NOT_FOUND}(없는 회원), {@code 409 MEMBER_WITHDRAWN}(탈퇴한 회원)
     * @throws IllegalArgumentException 기한이 지금이거나 지난 시각
     */
    @Transactional
    public void suspend(Long userId, Instant until) {
        User user = notWithdrawnUser(userId);
        user.suspend(until, appTime.now());
        eventPublisher.publishEvent(new MemberSuspendedEvent(userId, until));
    }

    /**
     * 정지 중이 아니면 DB는 그대로 두지만 이벤트는 발행한다. 정지 표시가 Redis에 남아 있으면(예: 지난 정지의 커밋 뒤 처리가 늦게 끝남) 함께 지워진다.
     *
     * @throws BusinessException {@code 404 NOT_FOUND}(없는 회원), {@code 409 MEMBER_WITHDRAWN}(탈퇴한 회원)
     */
    @Transactional
    public void unsuspend(Long userId) {
        User user = notWithdrawnUser(userId);
        user.unsuspend();
        eventPublisher.publishEvent(new MemberUnsuspendedEvent(userId));
    }

    /**
     * 커밋된 지금의 정지 상태. 정지 중이 아니거나 없는 회원이면 비어 있다.
     *
     * <p>커밋 뒤 처리({@link SuspensionListener})가 이벤트에 담긴 값이 아니라 DB를 다시 읽어 Redis를 맞추려고 쓴다. 정지와 해제가 거의 동시에
     * 커밋되면 커밋 뒤 처리의 순서가 뒤바뀔 수 있어서다 (해제의 처리가 먼저 끝나고 정지의 처리가 표시를 다시 쓰면, DB는 풀렸는데 기한 없는 정지
     * 표시가 계속 남는다). 커밋 뒤에는 원래 트랜잭션의 영속성 컨텍스트가 남아 있어 옛 값을 돌려주므로 새 트랜잭션에서 읽는다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<ActiveSuspension> currentSuspension(Long userId) {
        return userRepository
                .findById(userId)
                .filter(User::isSuspended)
                .map(user -> new ActiveSuspension(user.getSuspendedUntil()));
    }

    /** @param until 정지 기한. 기한 없는 정지면 null */
    public record ActiveSuspension(Instant until) {}

    private User notWithdrawnUser(Long userId) {
        User user = userRepository
                .findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "회원을 찾을 수 없습니다"));
        if (user.isWithdrawn()) {
            throw new BusinessException(AuthErrorCode.MEMBER_WITHDRAWN);
        }
        return user;
    }
}

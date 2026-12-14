package com.haruisland.admin.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminErrorCode;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.admin.dto.AdminMemberDetailResponse;
import com.haruisland.admin.repository.AdminUserRepository;
import com.haruisland.auth.AuthFacade;
import com.haruisland.auth.domain.User;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.security.Role;
import com.haruisland.common.time.AppTime;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 회원 정지·해제 (specs/admin.md "정지").
 *
 * <p>관리자 보호를 먼저 확인하고, 같은 트랜잭션에서 {@code AuthFacade.suspend}·{@code unsuspend}와 조치 이력을 남긴다. 조치 이력 저장이
 * 실패해 롤백되면 정지도, 로그인 기능의 커밋 뒤 처리(남은 토큰 막기, 연결 끊기)도 일어나지 않는다.
 *
 * <p>회원 행을 잠그고 읽어서 같은 회원의 정지·해제는 한 번에 하나씩 처리한다. 그래야 두 관리자가 동시에 풀어도 둘 다 "정지 중"을 읽고 해제 이력을 두
 * 번 남기지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AdminSuspensionService {

    private static final DateTimeFormatter UNTIL_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(AppTime.ZONE);

    private final AdminUserRepository userRepository;
    private final AuthFacade authFacade;
    private final AdminFacade adminFacade;
    private final AdminMemberService memberService;
    private final AppTime appTime;

    /**
     * 회원을 정지한다. 이미 정지 중이면 기한을 새 값으로 바꾸고 다시 이력에 남긴다.
     *
     * @param days 정지 일수. null이면 기한 없는 정지
     * @return 정지한 뒤의 회원 상세
     * @throws BusinessException 없는 회원 {@code 404 NOT_FOUND}, 관리자(자기 자신 포함) {@code 403 ADMIN_TARGET_FORBIDDEN}, 탈퇴한 회원
     *     {@code 409 MEMBER_WITHDRAWN}
     */
    @Transactional
    public AdminMemberDetailResponse suspend(Long adminId, Long userId, Integer days, String reason) {
        User target = findUser(userId);
        if (target.getRole() == Role.ADMIN) {
            throw new BusinessException(AdminErrorCode.ADMIN_TARGET_FORBIDDEN, "관리자 계정은 정지할 수 없습니다");
        }
        Instant until = days == null ? null : appTime.now().plus(Duration.ofDays(days));
        authFacade.suspend(userId, until);
        String period = days == null ? "기한 없는 정지" : days + "일 정지";
        adminFacade.recordAction(
                adminId, AdminActionType.SUSPEND, AdminTargetType.USER, userId, period + ": " + reason.strip());
        return memberService.detail(userId);
    }

    /**
     * 정지를 푼다. 정지 중이 아니면 아무것도 바꾸지 않고 이력에도 남기지 않는다 (같은 상태로 바꾼 문의 처리와 같은 규칙). 그래도 로그인 기능에는
     * 알려서, Redis에 남아 있을 수 있는 정지 표시를 지우게 한다.
     *
     * @return 해제한 뒤의 회원 상세
     * @throws BusinessException 없는 회원 {@code 404 NOT_FOUND}, 탈퇴한 회원 {@code 409 MEMBER_WITHDRAWN}
     */
    @Transactional
    public AdminMemberDetailResponse unsuspend(Long adminId, Long userId) {
        User target = findUser(userId);
        boolean wasSuspended = target.isSuspended();
        // 해제 전에 읽어 둔다. 같은 영속성 컨텍스트라 해제하면 값이 비워진다.
        Instant previousUntil = target.getSuspendedUntil();
        authFacade.unsuspend(userId);
        if (wasSuspended) {
            String previous = previousUntil == null ? "기한 없는 정지" : UNTIL_FORMAT.format(previousUntil) + "까지 정지";
            adminFacade.recordAction(
                    adminId, AdminActionType.UNSUSPEND, AdminTargetType.USER, userId, previous + " 해제");
        }
        return memberService.detail(userId);
    }

    /** 회원 행을 잠그고 읽는다. 트랜잭션이 끝날 때까지 같은 회원을 정지·해제하려는 다른 요청은 기다린다. */
    private User findUser(Long userId) {
        return userRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "회원을 찾을 수 없습니다"));
    }
}

package com.haruisland.admin.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.admin.dto.AdminSessionListResponse;
import com.haruisland.admin.dto.AdminSessionResponse;
import com.haruisland.admin.repository.AdminUserRepository;
import com.haruisland.auth.domain.User;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.island.IslandFacade;
import com.haruisland.world.OnlineUser;
import com.haruisland.world.WorldFacade;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 "접속 세션": 현재 접속자 목록과 강제 접속 종료 (specs/admin.md "현재 접속자", "강제 접속 종료"). */
@Service
@RequiredArgsConstructor
public class AdminSessionService {

    /** 연결한 사람 중 최근에 연결한 사람부터, 연결이 끊긴 사람은 맨 뒤 (그 안에서는 회원 번호 순). */
    private static final Comparator<OnlineUser> ORDER = Comparator.comparing(OnlineUser::connected)
            .reversed()
            .thenComparing(OnlineUser::connectedAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(OnlineUser::userId);

    private final WorldFacade worldFacade;
    private final IslandFacade islandFacade;
    private final AdminUserRepository userRepository;
    private final AdminFacade adminFacade;
    private final ApplicationEventPublisher events;

    /** 지금 접속해 있는 사람 모두. 닉네임과 섬 이름은 한 번씩 모아 읽는다. */
    @Transactional(readOnly = true)
    public AdminSessionListResponse list() {
        List<OnlineUser> online =
                worldFacade.onlineUsers().stream().sorted(ORDER).toList();
        if (online.isEmpty()) {
            return new AdminSessionListResponse(List.of());
        }
        Map<Long, String> nicknames =
                userRepository
                        .findAllByIdIn(online.stream().map(OnlineUser::userId).toList())
                        .stream()
                        .collect(Collectors.toMap(User::getId, User::displayName));
        Map<Long, String> islandNames = islandFacade.islandNames(online.stream()
                .map(OnlineUser::islandId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return new AdminSessionListResponse(online.stream()
                .map(user -> new AdminSessionResponse(
                        user.userId(),
                        nicknames.get(user.userId()),
                        user.islandId(),
                        user.islandId() == null ? null : islandNames.get(user.islandId()),
                        user.connected(),
                        user.connectedAt()))
                .toList());
    }

    /**
     * 그 회원의 실시간 연결을 끊는다. 현재 접속자 목록에 나오는 사람이 아니면 404이고 이력도 남기지 않는다. 있으면 조치 이력을 남기고, 커밋된 뒤에
     * close 4008로 끊는다 ({@link ForceDisconnectListener}). 관리자 자신이나 다른 관리자도 끊을 수 있다 (로그인은 그대로라 새로고침하면 다시
     * 들어옴).
     *
     * @throws BusinessException 접속해 있지 않음 {@code 404 NOT_FOUND}
     */
    @Transactional
    public void forceDisconnect(Long adminId, Long userId) {
        if (!worldFacade.isOnline(userId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "접속해 있지 않은 회원입니다");
        }
        adminFacade.recordAction(adminId, AdminActionType.FORCE_DISCONNECT, AdminTargetType.USER, userId, null);
        events.publishEvent(new ForceDisconnectedEvent(userId));
    }
}

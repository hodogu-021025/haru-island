package com.haruisland.chat.service;

import com.haruisland.auth.AuthFacade;
import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.chat.config.WarningProperties;
import com.haruisland.chat.domain.Warning;
import com.haruisland.chat.dto.WarningListResponse;
import com.haruisland.chat.dto.WarningResponse;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.chat.repository.WarningRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 경고 (specs/admin.md "경고"). 신고 처리로 쌓이고, 설정값에 닿으면 자동 정지한다. */
@Service
@RequiredArgsConstructor
public class WarningService {

    private final WarningRepository warningRepository;
    private final ChatUserRepository chatUserRepository;
    private final AuthFacade authFacade;
    private final WarningProperties warningProperties;
    private final AppTime appTime;
    private final ApplicationEventPublisher events;

    /**
     * 경고를 주고, 이 경고로 설정값에 닿으면 자동으로 정지까지 한다 (specs/admin.md "경고 3회가 되면 자동으로 7일 정지").
     *
     * <p>부르는 쪽 트랜잭션 안에서 돈다. 경고만 남고 정지는 안 된 상태로 끝나는 일이 없어야 하기 때문이다.
     *
     * <p>세기 전에 그 회원 행을 잠근다. 서로 다른 신고로 같은 회원에게 경고가 동시에 들어오면, 잠그지 않을 때는 각 요청이
     * 상대의 아직 커밋되지 않은 경고를 보지 못한다. 그러면 둘 다 설정값에 못 미친다고 세어 경고는 설정값만큼 쌓였는데
     * 정지는 안 된 채로 끝난다. 부르는 쪽이 이미 잠갔으면 기다리지 않고 지나간다.
     *
     * <p>자동 정지는 정지를 <b>늘리기만</b> 한다. 이미 기한 없는 정지이거나 더 긴 정지 중이면 그대로 둔다. 관리자가 직접
     * 건 30일 정지가 경고 한 번에 7일로 줄어들면 안 된다.
     *
     * @return 이 경고로 자동 정지를 걸었으면 true. 이미 더 길게 정지 중이라 그대로 뒀으면 false다. 관리자 화면이 "경고를
     *     줬고 정지까지 됐습니다"를 알리는 데 쓴다
     * @throws BusinessException 없는 회원이면 404, 탈퇴한 회원이면 409 {@code MEMBER_WITHDRAWN}
     */
    @Transactional
    public boolean give(Long userId, Long reportId, String reason) {
        User user = chatUserRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        // 경고 수가 설정값에 닿을 때만 정지에서 409가 나고 그 전에는 경고가 저장되던 것을, 처음부터 막는다.
        if (user.isWithdrawn()) {
            throw new BusinessException(AuthErrorCode.MEMBER_WITHDRAWN);
        }

        Warning saved = warningRepository.save(Warning.give(userId, reportId, reason));
        boolean suspended = suspendIfReached(user);
        // 접속 중이면 커밋 뒤에 배너를 바로 띄운다 (specs/admin.md "접속 중이면 /user/queue/notifications로 바로").
        events.publishEvent(new WarningGivenEvent(userId, WarningResponse.from(saved)));
        return suspended;
    }

    /** 경고 수가 설정값에 닿았으면 자동 정지를 건다. 이미 그만큼 정지 중이면 그대로 둔다. 새로 걸었으면 true. */
    private boolean suspendIfReached(User user) {
        if (warningRepository.countByUserId(user.getId()) < warningProperties.suspendAfter()) {
            return false;
        }
        Instant now = appTime.now();
        Instant until = now.plus(warningProperties.suspendFor());
        if (staysSuspendedUntil(user, until, now)) {
            return false;
        }
        authFacade.suspend(user.getId(), until);
        return true;
    }

    /** 지금 걸려 있는 정지가 {@code until}까지 이어지는지. 기한 없는 정지는 언제나 그렇다. 기한이 지난 정지는 정지로 보지 않는다. */
    private static boolean staysSuspendedUntil(User user, Instant until, Instant now) {
        if (!user.isSuspendedAt(now)) {
            return false;
        }
        Instant current = user.getSuspendedUntil();
        return current == null || !current.isBefore(until);
    }

    /**
     * 내가 받은 경고, 최근 것부터 (specs/admin.md {@code GET /api/me/warnings}).
     *
     * <p>{@code unconfirmed}면 아직 확인하지 않은 것만 준다. 로그인 후 첫 화면이 배너를 띄울 때 쓴다.
     *
     * <p>자동 정지 기준(몇 번에 며칠)도 함께 준다. "받은 경고" 창이 알려 주는 데 쓴다.
     */
    @Transactional(readOnly = true)
    public WarningListResponse myWarnings(Long userId, boolean unconfirmed) {
        List<Warning> warnings = unconfirmed
                ? warningRepository.findByUserIdAndConfirmedAtIsNullOrderByIdDesc(userId)
                : warningRepository.findByUserIdOrderByIdDesc(userId);
        return new WarningListResponse(
                warnings.stream().map(WarningResponse::from).toList(),
                warningProperties.suspendAfter(),
                warningProperties.suspendFor().toDays());
    }

    /**
     * 경고를 확인한다. 배너를 닫았다는 뜻일 뿐, 경고가 없어지는 것은 아니다 (관리자 화면에서는 그대로 센다).
     *
     * <p>남의 경고는 <b>없는 경고와 같은 404</b>다. 403으로 나누면 번호를 바꿔 가며 남이 경고를 받았는지 알아낼 수 있다.
     *
     * <p>이미 확인한 경고를 다시 확인해도 그대로 둔다. 배너를 두 번 닫는 것이 오류일 이유가 없고, 확인 시각은 처음 닫은 때가
     * 맞다 ({@code Warning.confirm}이 그렇게 만들어져 있다).
     */
    @Transactional
    public WarningResponse confirm(Long userId, Long warningId) {
        Warning warning = warningRepository
                .findById(warningId)
                .filter(found -> found.isOwnedBy(userId))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        warning.confirm(appTime.now());
        return WarningResponse.from(warning);
    }

    /**
     * 그 회원이 지금까지 받은 경고 수. 관리자 회원 상세의 "받은 경고"가 {@code ChatFacade}로 읽는다 (specs/admin.md "회원 상세").
     *
     * <p>확인했는지와 상관없이 전부 센다. 확인은 배너를 닫았다는 뜻일 뿐, 경고가 없어지는 것은 아니다.
     */
    @Transactional(readOnly = true)
    public long countOf(Long userId) {
        return warningRepository.countByUserId(userId);
    }
}

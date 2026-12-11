package com.haruisland.chat.service;

import com.haruisland.auth.AuthFacade;
import com.haruisland.chat.config.WarningProperties;
import com.haruisland.chat.domain.Warning;
import com.haruisland.chat.dto.WarningResponse;
import com.haruisland.chat.repository.WarningRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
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
    private final AuthFacade authFacade;
    private final WarningProperties warningProperties;
    private final AppTime appTime;
    private final ApplicationEventPublisher events;

    /**
     * 경고를 주고, 이 경고로 설정값에 닿으면 자동으로 정지까지 한다 (specs/admin.md "경고 3회가 되면 자동으로 7일 정지").
     *
     * <p>부르는 쪽 트랜잭션 안에서 돈다. 경고만 남고 정지는 안 된 상태로 끝나는 일이 없어야 하기 때문이다.
     *
     * <p>이미 정지 중인 회원이 또 경고를 받으면 기한이 새로 밀린다. {@code AuthFacade.suspend}가 그렇게 동작하고, 경고를
     * 거듭 받는 회원일수록 더 오래 막는 것이 맞다.
     *
     * @return 자동 정지까지 했으면 true. 관리자 화면이 "경고를 줬고 정지까지 됐습니다"를 알리는 데 쓴다
     */
    @Transactional
    public boolean give(Long userId, Long reportId, String reason) {
        Warning saved = warningRepository.save(Warning.give(userId, reportId, reason));

        long count = warningRepository.countByUserId(userId);
        boolean suspended = count >= warningProperties.suspendAfter();
        if (suspended) {
            authFacade.suspend(userId, appTime.now().plus(warningProperties.suspendFor()));
        }
        // 접속 중이면 커밋 뒤에 배너를 바로 띄운다 (specs/admin.md "접속 중이면 /user/queue/notifications로 바로").
        events.publishEvent(new WarningGivenEvent(userId, WarningResponse.from(saved)));
        return suspended;
    }

    /**
     * 내가 받은 경고, 최근 것부터 (specs/admin.md {@code GET /api/me/warnings}).
     *
     * <p>{@code unconfirmed}면 아직 확인하지 않은 것만 준다. 로그인 후 첫 화면이 배너를 띄울 때 쓴다.
     */
    @Transactional(readOnly = true)
    public List<WarningResponse> myWarnings(Long userId, boolean unconfirmed) {
        List<Warning> warnings = unconfirmed
                ? warningRepository.findByUserIdAndConfirmedAtIsNullOrderByIdDesc(userId)
                : warningRepository.findByUserIdOrderByIdDesc(userId);
        return warnings.stream().map(WarningResponse::from).toList();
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

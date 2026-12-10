package com.haruisland.chat.service;

import com.haruisland.auth.AuthFacade;
import com.haruisland.chat.config.WarningProperties;
import com.haruisland.chat.domain.Warning;
import com.haruisland.chat.repository.WarningRepository;
import com.haruisland.common.time.AppTime;
import lombok.RequiredArgsConstructor;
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
        warningRepository.save(Warning.give(userId, reportId, reason));

        long count = warningRepository.countByUserId(userId);
        if (count < warningProperties.suspendAfter()) {
            return false;
        }
        authFacade.suspend(userId, appTime.now().plus(warningProperties.suspendFor()));
        return true;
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

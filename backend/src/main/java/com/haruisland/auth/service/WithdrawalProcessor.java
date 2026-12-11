package com.haruisland.auth.service;

import com.haruisland.auth.MemberWithdrawnEvent;
import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.SocialAccountRepository;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AccountSuspendedException;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.SecurityErrorCode;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import com.haruisland.record.RecordFacade;
import com.haruisland.shop.ShopFacade;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 본인 확인이 끝난 회원을 한 트랜잭션으로 탈퇴시킨다 (specs/auth.md "회원 탈퇴").
 *
 * <p><b>부르는 순서가 잠금 순서다. 바꾸면 안 된다.</b>
 *
 * <ol>
 *   <li>상점: 지갑 행을 잠근다. 구매·충전·재화 지급은 지갑을 잠근 뒤 그 회원을 가리키는 행(보유 아이템, 재화 내역)을 넣는데, 이때 DB가 회원
 *       행을 확인한다. 탈퇴가 회원 행을 먼저 잠그고 지갑을 기다리면 둘이 서로를 기다린다.
 *   <li>섬: 섬 행을 id 순서로, 이어서 회원 행을 잠근다 (specs/island.md "동시 처리"와 같은 순서).
 *   <li>그 뒤에야 회원을 읽는다. 잠그기 전에 이 트랜잭션에서 회원을 읽어 두면, 그사이 정지·탈퇴가 커밋돼도 옛 값을 보게 된다.
 * </ol>
 *
 * <p>중간에 예외가 나면 앞에서 지운 것까지 모두 롤백되고, 커밋 뒤 처리({@link WithdrawalListener})도 일어나지 않는다.
 */
@Service
@RequiredArgsConstructor
public class WithdrawalProcessor {

    private final UserRepository userRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final ShopFacade shopFacade;
    private final IslandFacade islandFacade;
    private final RecordFacade recordFacade;
    private final ApplicationEventPublisher eventPublisher;
    private final AppTime appTime;

    /**
     * 이미 탈퇴한 회원이면(탈퇴 요청이 겹침) 아무것도 바꾸지 않고 끝낸다.
     *
     * @throws BusinessException 그사이 관리자가 됨 {@code 409 ADMIN_WITHDRAWAL_FORBIDDEN}, 그사이 정지됨 {@code 403 ACCOUNT_SUSPENDED}
     */
    @Transactional
    public void withdraw(Long userId) {
        shopFacade.deleteUserData(userId);
        islandFacade.deleteUserData(userId);

        User user = userRepository
                .findById(userId)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.ACCESS_TOKEN_INVALID));
        if (user.isWithdrawn()) {
            return;
        }
        Instant now = appTime.now();
        if (user.getRole() == Role.ADMIN) {
            throw new BusinessException(AuthErrorCode.ADMIN_WITHDRAWAL_FORBIDDEN);
        }
        if (user.isSuspendedAt(now)) {
            // 정지된 회원은 필터가 먼저 막지만, 본인 확인과 잠금 사이에 정지됐을 수 있다. 정지를 피해 탈퇴하고 다시 가입하지 못하게 막는다.
            throw new AccountSuspendedException(user.getSuspendedUntil());
        }

        recordFacade.deleteUserData(userId);
        socialAccountRepository.deleteByUserId(userId);
        user.withdraw(now);
        eventPublisher.publishEvent(new MemberWithdrawnEvent(userId));
    }
}

package com.haruisland.auth;

import com.haruisland.auth.service.MeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 로그인 기능(회원)을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class AuthFacade {

    private final MeService meService;

    /**
     * 그 회원이 고른 아바타 캐릭터와 펫. 예: world가 섬 입장 때 읽어 입장 스냅샷과 JOIN에 넣는다.
     *
     * <p>없는 회원이면 기본 캐릭터와 펫 없음을 준다. 입장 처리가 회원 조회 실패로 멈추지 않게 하기 위해서다 (로그인한 회원만 부르므로 실제로는
     * 생기지 않는다).
     */
    public AvatarLook findAvatar(Long userId) {
        return meService.findAvatar(userId);
    }
}

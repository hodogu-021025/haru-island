package com.haruisland.world.service;

import com.haruisland.auth.AvatarChangedEvent;
import com.haruisland.auth.AvatarLook;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 아바타 캐릭터나 펫을 바꾸면({@code PUT /api/me/avatar}) 그 사람이 들어가 있는 섬에 알린다 (specs/world.md의 {@code LOOK}).
 *
 * <p>바뀐 것이 커밋된 뒤에만 알린다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 섬에 없으면 아무것도 하지 않고, 다음에 들어올 때 새 생김새를
 * 읽는다.
 *
 * <p>이벤트에 담긴 값(바꾼 뒤의 값)을 그대로 쓴다. 한 사람이 거의 동시에 두 번 바꾸면 알림이 커밋 순서와 다르게 갈 수 있지만, 프론트가
 * 바꾸기 요청을 한 줄로 보내서(앞 요청이 끝난 뒤 다음 요청) 실제로는 생기지 않는다.
 */
@Component
@RequiredArgsConstructor
class AvatarChangeListener {

    private final IslandPresence presence;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onAvatarChanged(AvatarChangedEvent event) {
        presence.changeLook(event.userId(), new AvatarLook(event.character(), event.pet()));
    }
}

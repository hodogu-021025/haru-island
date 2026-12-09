package com.haruisland.auth;

/**
 * 회원이 아바타 캐릭터나 펫을 바꿨을 때 발행하는 이벤트 ({@code PUT /api/me/avatar}). 같은 값으로 바꾸면 발행하지 않는다.
 *
 * <p>바꾸는 트랜잭션 안에서 발행한다. 받는 쪽은 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}로 받는다 (CONVENTIONS.md "커밋
 * 뒤에 실행할 일"). 예: world가 그 회원이 들어가 있는 섬에 바뀐 모습을 알린다.
 *
 * @param pet 펫이 없으면 null
 */
public record AvatarChangedEvent(Long userId, String character, String pet) {}

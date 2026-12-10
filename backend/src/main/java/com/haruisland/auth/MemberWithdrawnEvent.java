package com.haruisland.auth;

/**
 * 회원이 탈퇴했을 때 발행하는 이벤트 (specs/auth.md "회원 탈퇴").
 *
 * <p>탈퇴하는 트랜잭션 안에서 발행한다. 받는 쪽은 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}로 받는다 (CONVENTIONS.md "커밋
 * 뒤에 실행할 일"). 로그인 기능이 받아 남은 토큰을 막고 실시간 연결을 끊는다 ({@code WithdrawalListener}).
 *
 * <p>탈퇴 때 지워야 하는 데이터는 이 이벤트로 지우지 않는다. 탈퇴와 한 트랜잭션이어야 해서 각 기능의 {@code XxxFacade.deleteUserData}를
 * 탈퇴 처리가 직접 부른다.
 */
public record MemberWithdrawnEvent(Long userId) {}

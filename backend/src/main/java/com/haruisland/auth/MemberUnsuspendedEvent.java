package com.haruisland.auth;

/**
 * 관리자가 회원의 정지를 풀었을 때 발행하는 이벤트 ({@link AuthFacade#unsuspend}). 정지 중이 아니었어도 발행한다 (남아 있을 수 있는 차단
 * 표시를 지우려고).
 *
 * <p>푸는 트랜잭션 안에서 발행한다. 받는 쪽은 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}로 받는다 (CONVENTIONS.md "커밋
 * 뒤에 실행할 일"). 로그인 기능이 받아 Redis의 정지 표시를 지운다 ({@code SuspensionListener}).
 */
public record MemberUnsuspendedEvent(Long userId) {}

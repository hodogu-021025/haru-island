package com.haruisland.auth;

import java.time.Instant;

/**
 * 관리자가 회원을 정지했을 때 발행하는 이벤트 ({@link AuthFacade#suspend}). 이미 정지 중인 회원의 기한을 바꿀 때도 발행한다.
 *
 * <p>정지하는 트랜잭션 안에서 발행한다. 받는 쪽은 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}로 받는다 (CONVENTIONS.md "커밋
 * 뒤에 실행할 일"). 로그인 기능이 받아 남은 토큰을 막고 실시간 연결을 끊는다 ({@code SuspensionListener}).
 *
 * @param until 정지 기한. 기한 없는 정지면 null
 */
public record MemberSuspendedEvent(Long userId, Instant until) {}

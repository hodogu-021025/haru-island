package com.haruisland.admin.service;

/**
 * 관리자가 강제 접속 종료를 했다. 조치 이력을 남기는 트랜잭션 안에서 발행하고, {@link ForceDisconnectListener}가 커밋된 뒤에 연결을 끊는다
 * (CONVENTIONS.md "커밋 뒤에 실행할 일").
 *
 * @param userId 끊을 회원
 */
record ForceDisconnectedEvent(Long userId) {}

package com.haruisland.common.security;

/**
 * 로그인한 사용자. 컨트롤러는 {@code @AuthenticationPrincipal AuthUser user}로 받는다.
 *
 * <p>내 userId는 요청 본문·경로·쿼리에서 받지 않고 항상 여기서 꺼낸다. 사용자가 고칠 수 있는 값을 믿으면 남의 계정으로 행동할 수 있다. 모든
 * 기능의 컨트롤러가 쓰므로 auth가 아니라 common에 둔다.
 */
public record AuthUser(Long userId, Role role) {}

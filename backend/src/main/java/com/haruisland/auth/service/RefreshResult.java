package com.haruisland.auth.service;

/**
 * 재발급 결과. 여러 탭이 거의 동시에 재발급해 유예로 통과했어도 Refresh Token(지금 유효한 jti)을 함께 준다.
 */
public record RefreshResult(IssuedToken accessToken, IssuedToken refreshToken) {}

package com.haruisland.auth.service;

/** 로그인 결과. Access Token은 응답 본문으로, Refresh Token은 쿠키로 나간다. */
public record LoginResult(IssuedToken accessToken, IssuedToken refreshToken) {}

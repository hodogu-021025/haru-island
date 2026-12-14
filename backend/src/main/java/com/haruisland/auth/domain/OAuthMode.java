package com.haruisland.auth.domain;

/**
 * 구글 로그인을 무엇을 하려고 시작했는지. 인가 요청과 함께 Redis에 저장하고, 구글에서 돌아왔을 때 이 값으로 처리를 나눈다.
 *
 * <p>지금은 로그인뿐이다. 설정의 구글 계정 연결과 탈퇴 본인 확인은 이 값을 늘려 붙인다.
 */
public enum OAuthMode {
    LOGIN
}

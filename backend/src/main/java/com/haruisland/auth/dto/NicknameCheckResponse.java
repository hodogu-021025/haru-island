package com.haruisland.auth.dto;

/**
 * 닉네임 중복 확인 응답. 입력 중 안내용이라, 가입 요청 때 다시 검사한다.
 *
 * @param available 아무도 쓰지 않는 닉네임이면 true (대소문자 무시)
 */
public record NicknameCheckResponse(boolean available) {}

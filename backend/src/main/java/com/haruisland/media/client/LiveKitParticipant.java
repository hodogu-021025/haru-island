package com.haruisland.media.client;

/**
 * LiveKit 방의 참가자 하나 ({@code ListParticipants} 응답의 {@code participants[]}). 쓰는 필드만 받는다.
 *
 * @param identity 토큰의 {@code sub}. 우리 서버가 만든 토큰이면 회원 번호를 글자로 넣은 것이다
 */
public record LiveKitParticipant(String identity) {}

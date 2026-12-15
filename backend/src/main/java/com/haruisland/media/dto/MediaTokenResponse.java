package com.haruisland.media.dto;

/**
 * LiveKit 방 토큰 (specs/media.md "토큰 발급"). 프론트는 {@code url}과 {@code token}으로 방에 접속한다.
 *
 * <p>예: {@code { "url": "wss://my-project.livekit.cloud", "token": "eyJ...", "roomName": "island-4" }}
 *
 * @param url 접속할 LiveKit 서버 주소
 * @param token 이 방 하나에만 들어갈 수 있는 짧은 토큰
 * @param roomName 서버가 정한 방 이름. 프론트가 정하지 않는다
 */
public record MediaTokenResponse(String url, String token, String roomName) {}

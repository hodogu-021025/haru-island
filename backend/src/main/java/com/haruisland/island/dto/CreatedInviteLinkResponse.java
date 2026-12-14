package com.haruisland.island.dto;

import java.time.Instant;

/**
 * 새로 만든 초대 링크. 프론트는 {@code https://<배포 주소>/invite/{token}}으로 링크를 만든다.
 *
 * @param token 토큰 원문. 서버는 해시만 저장하므로 이 응답에서만 볼 수 있다.
 */
public record CreatedInviteLinkResponse(String token, Instant expiresAt) {}

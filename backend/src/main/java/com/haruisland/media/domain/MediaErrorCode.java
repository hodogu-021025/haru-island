package com.haruisland.media.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/**
 * 음성·화상 에러 코드 (specs/errors.md). 지금 들어가 있지 않은 섬의 방 토큰은 채팅 보내기와 같이 {@code NOT_ISLAND_MEMBER}를 쓴다.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum MediaErrorCode implements ErrorCode {
    /** 서버에 LiveKit 주소·키가 없거나 쓸 수 없다. 프론트는 음성·화상 없이 섬을 그대로 쓴다. */
    MEDIA_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 음성·화상을 쓸 수 없어요");

    private final HttpStatus status;
    private final String message;
}

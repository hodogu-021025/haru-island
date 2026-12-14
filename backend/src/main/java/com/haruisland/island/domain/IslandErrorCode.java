package com.haruisland.island.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum IslandErrorCode implements ErrorCode {
    NOT_ISLAND_MEMBER(HttpStatus.FORBIDDEN, "이 섬의 멤버가 아닙니다"),
    NOT_ISLAND_OWNER(HttpStatus.FORBIDDEN, "섬장만 할 수 있습니다"),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "그 닉네임의 회원이 없습니다"),
    INVITE_NOT_ALLOWED(HttpStatus.CONFLICT, "다른 섬에서 나와야 초대할 수 있습니다"),
    INVITEE_UNAVAILABLE(HttpStatus.CONFLICT, "지금은 초대할 수 없는 사용자입니다"),
    ISLAND_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "이미 다른 섬에 속해 있습니다. 그 섬에서 나와야 수락할 수 있습니다"),
    OWNER_HAS_MEMBERS(HttpStatus.CONFLICT, "내 섬에 섬원이 있으면 다른 섬의 초대를 수락할 수 없습니다"),
    ISLAND_FULL(HttpStatus.CONFLICT, "섬 인원이 가득 찼습니다"),
    INVITE_EXPIRED(HttpStatus.GONE, "유효하지 않은 초대입니다"),
    OWNER_CANNOT_LEAVE(HttpStatus.CONFLICT, "섬장은 내 섬에서 나갈 수 없습니다");

    private final HttpStatus status;
    private final String message;
}

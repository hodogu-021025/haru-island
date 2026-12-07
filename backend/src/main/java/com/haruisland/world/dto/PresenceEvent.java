package com.haruisland.world.dto;

import com.haruisland.world.domain.PresenceType;

/**
 * {@code /topic/island/{islandId}/presence}로 보내는 입장·퇴장 알림. 닉네임은 프론트가 섬 멤버 목록에서 찾는다.
 *
 * <p>예: {@code { "type": "LEAVE", "userId": 7 }}
 */
public record PresenceEvent(PresenceType type, Long userId) {

    public static PresenceEvent join(Long userId) {
        return new PresenceEvent(PresenceType.JOIN, userId);
    }

    public static PresenceEvent leave(Long userId) {
        return new PresenceEvent(PresenceType.LEAVE, userId);
    }
}

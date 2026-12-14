package com.haruisland.world.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.haruisland.auth.AvatarLook;
import com.haruisland.world.domain.PresenceType;

/**
 * {@code /topic/island/{islandId}/presence}로 보내는 입장·퇴장·생김새 바뀜 알림. 닉네임은 프론트가 섬 멤버 목록에서 찾는다.
 *
 * <p>예: {@code { "type": "JOIN", "userId": 7, "avatar": { "character": "character-robot", "pet": "animal-dog" } }},
 * {@code { "type": "LEAVE", "userId": 7 }}
 *
 * @param avatar 들어온 사람(JOIN)이나 바꾼 사람(LOOK)의 캐릭터와 펫. LEAVE에는 없다 (JSON에서 빠짐)
 */
public record PresenceEvent(
        PresenceType type,
        Long userId,
        @JsonInclude(JsonInclude.Include.NON_NULL) AvatarLook avatar) {

    public static PresenceEvent join(Long userId, AvatarLook avatar) {
        return new PresenceEvent(PresenceType.JOIN, userId, avatar);
    }

    public static PresenceEvent leave(Long userId) {
        return new PresenceEvent(PresenceType.LEAVE, userId, null);
    }

    public static PresenceEvent look(Long userId, AvatarLook avatar) {
        return new PresenceEvent(PresenceType.LOOK, userId, avatar);
    }
}

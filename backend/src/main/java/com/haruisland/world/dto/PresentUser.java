package com.haruisland.world.dto;

import com.haruisland.auth.AvatarLook;

/**
 * 섬 입장 스냅샷의 접속자 한 명: 마지막 위치와 아바타 생김새(캐릭터·펫).
 *
 * <p>위치는 {@link UserPose}와 같은 이름이다. 들어온 뒤 아직 움직이지 않았으면 {@code userId}와 {@code avatar} 말고 모두 null이고, 프론트는
 * 기본 위치에 그린다. 생김새는 이동 메시지에는 넣지 않는다 (초당 10번 보내는 메시지라 바뀔 때만 presence의 {@code LOOK}으로 알린다).
 *
 * <p>예: {@code { "userId": 7, "seq": 1042, "x": 12.3, "z": -4.1, "rotY": 1.57, "animState": "WALK",
 * "avatar": { "character": "character-robot", "pet": "animal-dog" } }}
 *
 * @param avatar 캐릭터와 펫. 펫이 없으면 {@code pet}이 null
 */
public record PresentUser(Long userId, Long seq, Double x, Double z, Double rotY, String animState, AvatarLook avatar) {

    public static PresentUser of(Long userId, Pose pose, AvatarLook avatar) {
        if (pose == null) {
            return new PresentUser(userId, null, null, null, null, null, avatar);
        }
        return new PresentUser(userId, pose.seq(), pose.x(), pose.z(), pose.rotY(), pose.animState(), avatar);
    }
}

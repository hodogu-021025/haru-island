package com.haruisland.world.dto;

/**
 * 한 사람의 위치. 이동 중계({@code /topic/island/{islandId}/move})와 섬 입장 스냅샷의 접속자 목록에 쓴다.
 *
 * <p>스냅샷에서 들어온 뒤 아직 움직이지 않은 사람은 {@code userId} 말고 모두 null이다. 프론트는 기본 위치에 그린다.
 *
 * <p>예: {@code { "userId": 7, "seq": 1042, "x": 12.3, "z": -4.1, "rotY": 1.57, "animState": "WALK" }}
 */
public record UserPose(Long userId, Long seq, Double x, Double z, Double rotY, String animState) {

    public static UserPose of(Long userId, Pose pose) {
        if (pose == null) {
            return new UserPose(userId, null, null, null, null, null);
        }
        return new UserPose(userId, pose.seq(), pose.x(), pose.z(), pose.rotY(), pose.animState());
    }
}

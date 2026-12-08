package com.haruisland.auth.dto;

import com.haruisland.auth.domain.User;
import com.haruisland.common.security.Role;

/**
 * 내 정보.
 *
 * @param email 구글로만 가입한 회원은 null
 * @param hasPassword 이메일·비밀번호로 로그인할 수 있는지. 설정 화면과 탈퇴 본인 확인 방식을 정하는 데 쓴다
 * @param googleConnected 구글 계정이 연결돼 있는지 (구글로 가입했거나 설정에서 연결함)
 * @param avatar 3D 섬의 내 아바타 캐릭터와 펫
 */
public record MeResponse(
        Long id,
        String email,
        String nickname,
        Role role,
        boolean hasPassword,
        boolean googleConnected,
        AvatarResponse avatar) {

    public static MeResponse from(User user, boolean googleConnected) {
        return new MeResponse(
                user.getId(),
                user.getEmail(),
                user.getNickname(),
                user.getRole(),
                user.hasPassword(),
                googleConnected,
                AvatarResponse.from(user));
    }
}

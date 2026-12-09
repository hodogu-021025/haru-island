package com.haruisland.auth.dto;

import com.haruisland.auth.domain.User;

/**
 * 내 아바타 캐릭터와 펫.
 *
 * @param pet 펫이 없으면 null
 */
public record AvatarResponse(String character, String pet) {

    public static AvatarResponse from(User user) {
        return new AvatarResponse(user.getAvatarCharacter(), user.getAvatarPet());
    }
}

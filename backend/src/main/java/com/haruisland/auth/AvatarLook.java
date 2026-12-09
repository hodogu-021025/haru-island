package com.haruisland.auth;

/**
 * 회원이 고른 아바타 캐릭터와 펫. 다른 기능(world)이 섬 입장 때 {@link AuthFacade#findAvatar}로 읽는다.
 *
 * @param character 캐릭터 모델 이름 (예: {@code character-male-a})
 * @param pet 펫 모델 이름 (예: {@code animal-dog}). 펫이 없으면 null
 */
public record AvatarLook(String character, String pet) {}

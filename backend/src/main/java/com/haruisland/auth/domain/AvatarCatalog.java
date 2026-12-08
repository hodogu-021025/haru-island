package com.haruisland.auth.domain;

import java.util.Set;

/**
 * 고를 수 있는 아바타 캐릭터와 펫 이름 (specs/auth.md "아바타 캐릭터·펫").
 *
 * <p>프론트의 3D 모델 목록과 같아야 한다: 캐릭터는 {@code frontend/src/features/world/assets.ts}의 {@code CHARACTERS}, 펫은 같은 파일의
 * {@code PETS}. 모델을 늘리거나 빼면 두 곳을 함께 고친다. DB는 이름 모양만 확인한다 ({@code ck_users_avatar_character},
 * {@code ck_users_avatar_pet}).
 */
public final class AvatarCatalog {

    /** 고른 적이 없는 회원의 캐릭터. DB 기본값과 같다. */
    public static final String DEFAULT_CHARACTER = "character-male-a";

    /** Kenney Mini Characters 20종. */
    public static final Set<String> CHARACTERS = Set.of(
            "character-male-a",
            "character-male-b",
            "character-male-c",
            "character-male-d",
            "character-male-e",
            "character-male-f",
            "character-male-g",
            "character-female-a",
            "character-female-b",
            "character-female-c",
            "character-female-d",
            "character-female-e",
            "character-female-f",
            "character-alien",
            "character-knight",
            "character-raider",
            "character-robot",
            "character-soldier",
            "character-worker",
            "character-zombie");

    /** Kenney Cube Pets 24종. 펫이 없으면 null이다. */
    public static final Set<String> PETS = Set.of(
            "animal-beaver",
            "animal-bee",
            "animal-bunny",
            "animal-cat",
            "animal-caterpillar",
            "animal-chick",
            "animal-cow",
            "animal-crab",
            "animal-deer",
            "animal-dog",
            "animal-elephant",
            "animal-fish",
            "animal-fox",
            "animal-giraffe",
            "animal-hog",
            "animal-koala",
            "animal-lion",
            "animal-monkey",
            "animal-panda",
            "animal-parrot",
            "animal-penguin",
            "animal-pig",
            "animal-polar",
            "animal-tiger");

    private AvatarCatalog() {}

    public static boolean isCharacter(String name) {
        return name != null && CHARACTERS.contains(name);
    }

    /** 펫 이름이 목록에 있는지. 펫 없음(null)도 고를 수 있으므로 true. */
    public static boolean isPetOrNone(String name) {
        return name == null || PETS.contains(name);
    }
}

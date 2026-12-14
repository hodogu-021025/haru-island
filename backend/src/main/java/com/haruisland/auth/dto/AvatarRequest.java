package com.haruisland.auth.dto;

import com.haruisland.auth.domain.AvatarCatalog;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 아바타 캐릭터·펫 바꾸기. 두 값을 모두 덮어쓴다.
 *
 * @param character 캐릭터 모델 이름. 필수
 * @param pet 펫 모델 이름. 펫을 두지 않으려면 null
 */
public record AvatarRequest(
        @NotBlank(message = "캐릭터를 골라 주세요") @CharacterName String character,
        @PetName String pet) {

    /** 고를 수 있는 캐릭터인지 ({@link AvatarCatalog#CHARACTERS}). 비어 있는 값은 {@code @NotBlank}가 막으므로 통과시킨다. */
    @Documented
    @Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = CharacterName.Validator.class)
    public @interface CharacterName {

        String message() default "고를 수 없는 캐릭터입니다";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<CharacterName, String> {
            @Override
            public boolean isValid(String value, ConstraintValidatorContext context) {
                return value == null || value.isBlank() || AvatarCatalog.isCharacter(value);
            }
        }
    }

    /** 고를 수 있는 펫인지 ({@link AvatarCatalog#PETS}). 펫 없음(null)은 통과시킨다. */
    @Documented
    @Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = PetName.Validator.class)
    public @interface PetName {

        String message() default "고를 수 없는 펫입니다";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<PetName, String> {
            @Override
            public boolean isValid(String value, ConstraintValidatorContext context) {
                return AvatarCatalog.isPetOrNone(value);
            }
        }
    }
}

package com.haruisland.auth.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import com.haruisland.common.security.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 회원.
 *
 * <p>다른 기능의 엔티티는 이 엔티티를 읽기용 연관 관계({@code @ManyToOne(fetch = FetchType.LAZY) User})로만 참조할 수 있다. 화면에
 * 이름을 보여 줄 때는 {@link #displayName()}을 쓴다 (탈퇴한 회원은 닉네임이 비어 있음).
 *
 * <p>회원은 지우지 않는다. 탈퇴하면 상태를 WITHDRAWN으로 바꾸고 이메일·비밀번호·닉네임을 비워서, 이 행을 가리키는 다른 기록(결제, 신고,
 * 다른 섬에 남긴 일정·채팅)을 그대로 둔다.
 *
 * <p>고칠 때는 바뀐 컬럼만 UPDATE한다 ({@code @DynamicUpdate}). 이 행은 아바타 바꾸기, 정지, 탈퇴처럼 여러 곳에서 고치는데, 전체 컬럼을
 * 쓰면 한쪽이 읽어 둔 옛 값으로 다른 쪽의 변경(예: 아바타를 바꾸는 사이 커밋된 정지)을 되돌린다.
 */
@Entity
@DynamicUpdate
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

    /** 탈퇴한 회원을 화면에 보여 줄 때 쓰는 이름. */
    public static final String WITHDRAWN_DISPLAY_NAME = "탈퇴한 사용자";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 자체 가입 회원의 로그인 ID. 구글로만 가입한 회원과 탈퇴 회원은 null. */
    @Column(length = 255)
    private String email;

    /**
     * BCrypt 해시. 자체 가입 회원만 있다.
     *
     * <p>다른 기능도 이 엔티티를 참조할 수 있어서 getter를 두지 않는다. 비밀번호 확인은 {@link #passwordMatches}로만 한다.
     */
    @Getter(AccessLevel.NONE)
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    /** 탈퇴 회원은 null. 화면에는 {@link #displayName()}을 쓴다. */
    @Column(length = 12)
    private String nickname;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    /** 정지 기한. 정지 상태일 때만 있고, 정지 상태인데 비어 있으면 기한 없는 정지. */
    @Column(name = "suspended_until")
    private Instant suspendedUntil;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    /** 3D 섬의 내 아바타 캐릭터 모델 이름 ({@link AvatarCatalog#CHARACTERS}). */
    @Column(name = "avatar_character", nullable = false, length = 40)
    private String avatarCharacter;

    /** 아바타를 따라다니는 펫 모델 이름 ({@link AvatarCatalog#PETS}). 펫이 없으면 null. */
    @Column(name = "avatar_pet", length = 40)
    private String avatarPet;

    private User(String email, String passwordHash, String nickname) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.nickname = normalizeNickname(Objects.requireNonNull(nickname, "nickname"));
        this.role = Role.USER;
        this.status = UserStatus.ACTIVE;
        this.avatarCharacter = AvatarCatalog.DEFAULT_CHARACTER;
    }

    /**
     * 이메일·비밀번호로 가입한 회원.
     *
     * @param email 사용자가 입력한 이메일. 여기서 정규화한다
     * @param passwordHash BCrypt로 해시한 비밀번호. 평문을 넣지 않는다
     * @param nickname 사용자가 입력한 닉네임. 여기서 정규화한다
     */
    public static User signUpWithEmail(String email, String passwordHash, String nickname) {
        return new User(
                normalizeEmail(Objects.requireNonNull(email, "email")),
                Objects.requireNonNull(passwordHash, "passwordHash"),
                nickname);
    }

    /** 구글로만 가입한 회원. 이메일과 비밀번호가 없고, 구글 계정은 social_accounts에 따로 저장한다. */
    public static User signUpWithGoogle(String nickname) {
        return new User(null, null, nickname);
    }

    /**
     * 이메일을 저장·비교할 모양으로 바꾼다: 앞뒤 공백 제거, 소문자.
     *
     * <p>저장할 때와 조회할 때 같은 함수를 써야 한다. 그래서 {@code A@b.com}과 {@code a@b.com}은 같은 계정이다.
     */
    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * 닉네임을 저장·비교할 모양으로 바꾼다: 앞뒤 공백 제거, 유니코드 NFC 정규화.
     *
     * <p>같은 한글도 입력 환경에 따라 내부 표현이 다를 수 있어서(예: Mac에서 복사한 글자), 정규화하지 않으면 눈으로는 같은 닉네임이 둘 생긴다.
     * 대소문자는 바꾸지 않고 입력한 모양 그대로 저장한다. 중복은 DB가 대소문자를 무시하고 막는다.
     */
    public static String normalizeNickname(String nickname) {
        return Normalizer.normalize(nickname.strip(), Normalizer.Form.NFC);
    }

    /** 화면에 보여 줄 이름. 탈퇴한 회원이면 "탈퇴한 사용자". */
    public String displayName() {
        return isWithdrawn() ? WITHDRAWN_DISPLAY_NAME : nickname;
    }

    /**
     * 입력한 비밀번호가 맞는지. 비밀번호가 없는 회원(구글로만 가입)은 항상 false.
     *
     * @param rawPassword 사용자가 입력한 비밀번호
     * @param encoder 가입할 때 해시를 만든 것과 같은 인코더 (BCrypt)
     */
    public boolean passwordMatches(String rawPassword, PasswordEncoder encoder) {
        return passwordHash != null && encoder.matches(rawPassword, passwordHash);
    }

    /** 이메일·비밀번호로 로그인할 수 있는 회원인지. */
    public boolean hasPassword() {
        return passwordHash != null;
    }

    public boolean isSuspended() {
        return status == UserStatus.SUSPENDED;
    }

    public boolean isWithdrawn() {
        return status == UserStatus.WITHDRAWN;
    }

    /**
     * 아바타 캐릭터와 펫을 바꾼다. 이름은 요청에서 이미 확인했지만, 다른 길로 잘못된 값이 들어오지 않게 여기서도 막는다.
     *
     * @param pet 펫을 두지 않으려면 null
     * @return 실제로 바뀌었으면 true. 같은 값이면 false (바뀜 알림을 보내지 않으려고 쓴다)
     * @throws IllegalArgumentException 고를 수 없는 이름
     */
    public boolean changeAvatar(String character, String pet) {
        if (!AvatarCatalog.isCharacter(character) || !AvatarCatalog.isPetOrNone(pet)) {
            throw new IllegalArgumentException("고를 수 없는 아바타: " + character + ", " + pet);
        }
        if (character.equals(avatarCharacter) && Objects.equals(pet, avatarPet)) {
            return false;
        }
        this.avatarCharacter = character;
        this.avatarPet = pet;
        return true;
    }

    /**
     * 관리자가 정지한다. 이미 정지 중이면 기한을 새 값으로 바꾼다 (늘리기·줄이기·기한 없애기 모두).
     *
     * @param until 정지 기한. 기한 없는 정지면 null
     * @param now 기한이 미래인지 확인하는 기준
     * @throws IllegalStateException 탈퇴한 회원 (부르는 쪽이 먼저 막는다)
     * @throws IllegalArgumentException 기한이 지금이거나 지난 시각 (정지하자마자 풀리는 정지)
     */
    public void suspend(Instant until, Instant now) {
        if (isWithdrawn()) {
            throw new IllegalStateException("탈퇴한 회원은 정지할 수 없음: " + id);
        }
        if (until != null && !until.isAfter(now)) {
            throw new IllegalArgumentException("정지 기한이 지금보다 뒤여야 함: " + until);
        }
        this.status = UserStatus.SUSPENDED;
        this.suspendedUntil = until;
    }

    /**
     * 관리자가 정지를 푼다. 정지 중이 아니면 아무것도 바꾸지 않는다.
     *
     * @throws IllegalStateException 탈퇴한 회원 (부르는 쪽이 먼저 막는다)
     */
    public void unsuspend() {
        if (isWithdrawn()) {
            throw new IllegalStateException("탈퇴한 회원은 정지를 풀 수 없음: " + id);
        }
        if (isSuspended()) {
            this.status = UserStatus.ACTIVE;
            this.suspendedUntil = null;
        }
    }

    /**
     * 탈퇴한다. 행은 남기고 개인 정보(이메일·비밀번호·닉네임)만 비운다. 이 행을 가리키는 결제·신고·다른 섬의 일정과 채팅이 깨지지 않고,
     * 화면에는 {@link #displayName()}이 "탈퇴한 사용자"로 보인다. 아바타 캐릭터·펫은 개인 정보가 아니라 그대로 둔다.
     *
     * <p>탈퇴한 회원은 정지 기한이 비어 있어야 하므로(DB 제약) 함께 비운다.
     *
     * @throws IllegalStateException 이미 탈퇴한 회원 (부르는 쪽이 먼저 확인한다)
     */
    public void withdraw(Instant now) {
        if (isWithdrawn()) {
            throw new IllegalStateException("이미 탈퇴한 회원: " + id);
        }
        this.email = null;
        this.passwordHash = null;
        this.nickname = null;
        this.status = UserStatus.WITHDRAWN;
        this.suspendedUntil = null;
        this.withdrawnAt = Objects.requireNonNull(now, "now");
    }

    /** 지금 정지 중인지. 기한이 지난 정지는 로그인할 때 풀리므로({@link #liftSuspensionIfExpired}) 정지로 보지 않는다. */
    public boolean isSuspendedAt(Instant now) {
        return isSuspended() && (suspendedUntil == null || suspendedUntil.isAfter(now));
    }

    /**
     * 정지 기한이 지났으면 정지를 푼다. 기한 없는 정지는 풀지 않는다.
     *
     * <p>정지를 풀어 주는 예약 작업이 따로 없어서, 로그인할 때 확인한다. 정지가 아닌 회원은 정지 기한이 비어 있어야 하므로(DB 제약) 함께
     * 비운다.
     */
    public void liftSuspensionIfExpired(Instant now) {
        if (isSuspended() && !isSuspendedAt(now)) {
            this.status = UserStatus.ACTIVE;
            this.suspendedUntil = null;
        }
    }
}

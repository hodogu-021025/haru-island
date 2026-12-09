package com.haruisland.auth.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 회원과 연결된 소셜 계정.
 *
 * <p>구글 사용자는 {@link #providerUserId}(구글의 {@code sub})로 찾는다. 구글 계정의 이메일은 바뀔 수 있지만 {@code sub}는 바뀌지 않는다.
 * {@link #email}은 화면 표시용이라 로그인이나 계정 찾기에 쓰지 않는다.
 */
@Entity
@Table(name = "social_accounts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SocialAccount extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SocialProvider provider;

    @Column(name = "provider_user_id", nullable = false, length = 255)
    private String providerUserId;

    /** 구글 계정 이메일. 구글이 주지 않으면 null. */
    @Column(length = 255)
    private String email;

    private SocialAccount(Long userId, SocialProvider provider, String providerUserId, String email) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.providerUserId = Objects.requireNonNull(providerUserId, "providerUserId");
        this.email = email;
    }

    /**
     * @param sub 구글의 사용자 고유 ID
     * @param email 구글 계정 이메일 (표시용, 없으면 null)
     */
    public static SocialAccount google(Long userId, GoogleIdentity identity) {
        return new SocialAccount(userId, SocialProvider.GOOGLE, identity.sub(), identity.email());
    }
}

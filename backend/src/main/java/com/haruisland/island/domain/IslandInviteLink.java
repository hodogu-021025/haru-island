package com.haruisland.island.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 초대 링크. 여러 사람이 같은 링크로 들어올 수 있고, 유효기간(7일)이 지나거나 폐기될 때까지 쓸 수 있다.
 *
 * <p>토큰 원문은 만들 때 한 번만 응답으로 보여 주고, 여기에는 해시만 둔다 ({@link InviteLinkToken}).
 */
@Entity
@Table(name = "island_invite_links")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IslandInviteLink extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "island_id", nullable = false, updatable = false)
    private Island island;

    @Column(name = "creator_id", nullable = false, updatable = false)
    private Long creatorId;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private boolean revoked;

    private IslandInviteLink(Island island, Long creatorId, String tokenHash, Instant expiresAt) {
        this.island = Objects.requireNonNull(island, "island");
        this.creatorId = Objects.requireNonNull(creatorId, "creatorId");
        this.tokenHash = Objects.requireNonNull(tokenHash, "tokenHash");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /** 닉네임 초대와 같은 유효기간({@link IslandInvite#VALID_FOR}). */
    public static IslandInviteLink create(Island island, Long creatorId, InviteLinkToken token, Instant now) {
        return new IslandInviteLink(island, creatorId, token.hash(), now.plus(IslandInvite.VALID_FOR));
    }

    /** 폐기되지 않았고 만료 전이면 true. */
    public boolean isValidAt(Instant now) {
        return !revoked && now.isBefore(expiresAt);
    }

    public void revoke() {
        this.revoked = true;
    }
}

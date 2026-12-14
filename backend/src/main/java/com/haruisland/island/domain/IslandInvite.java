package com.haruisland.island.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 닉네임 초대 한 건. 받는 사람이 수락해야 멤버가 된다. */
@Entity
@Table(name = "island_invites")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IslandInvite extends BaseTimeEntity {

    /** 초대 유효기간 (specs/island.md). */
    public static final Duration VALID_FOR = Duration.ofDays(7);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "island_id", nullable = false, updatable = false)
    private Island island;

    @Column(name = "inviter_id", nullable = false, updatable = false)
    private Long inviterId;

    @Column(name = "invitee_id", nullable = false, updatable = false)
    private Long inviteeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InviteStatus status;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    private IslandInvite(Island island, Long inviterId, Long inviteeId, Instant expiresAt) {
        this.island = Objects.requireNonNull(island, "island");
        this.inviterId = Objects.requireNonNull(inviterId, "inviterId");
        this.inviteeId = Objects.requireNonNull(inviteeId, "inviteeId");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.status = InviteStatus.PENDING;
    }

    public static IslandInvite create(Island island, Long inviterId, Long inviteeId, Instant now) {
        return new IslandInvite(island, inviterId, inviteeId, now.plus(VALID_FOR));
    }

    /** 대기 중이고 만료 전이면 true. */
    public boolean isValidAt(Instant now) {
        return status == InviteStatus.PENDING && now.isBefore(expiresAt);
    }

    public boolean isPending() {
        return status == InviteStatus.PENDING;
    }

    public void accept() {
        this.status = InviteStatus.ACCEPTED;
    }

    public void decline() {
        this.status = InviteStatus.DECLINED;
    }

    public void cancel() {
        this.status = InviteStatus.CANCELED;
    }

    public void expire() {
        this.status = InviteStatus.EXPIRED;
    }
}

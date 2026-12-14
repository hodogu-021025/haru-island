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
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 섬 소속 한 줄. 섬장도 OWNER로 한 줄 가진다. */
@Entity
@Table(name = "island_members")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IslandMember extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "island_id", nullable = false, updatable = false)
    private Island island;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IslandRole role;

    private IslandMember(Island island, Long userId, IslandRole role) {
        this.island = Objects.requireNonNull(island, "island");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.role = role;
    }

    /** 섬장 자신의 소속. 내 섬을 만들 때 함께 만든다. */
    public static IslandMember ownerOf(Island island) {
        return new IslandMember(island, island.getOwnerId(), IslandRole.OWNER);
    }

    /** 초대를 수락해 들어온 섬원. */
    public static IslandMember memberOf(Island island, Long userId) {
        return new IslandMember(island, userId, IslandRole.MEMBER);
    }
}

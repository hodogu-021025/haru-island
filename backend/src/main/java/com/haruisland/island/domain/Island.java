package com.haruisland.island.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "islands")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Island extends BaseTimeEntity {

    private static final String DEFAULT_NAME_SUFFIX = "의 섬";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private Long ownerId;

    @Column(nullable = false, length = 30)
    private String name;

    /** 적용한 섬 테마 아이템. null이면 기본 테마. */
    @Column(name = "theme_item_id")
    private Long themeItemId;

    private Island(Long ownerId, String name) {
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.name = name;
    }

    /** 회원가입 때 만드는 내 섬. 이름은 "{닉네임}의 섬". */
    public static Island createFor(Long ownerId, String ownerNickname) {
        Objects.requireNonNull(ownerNickname, "ownerNickname");
        return new Island(ownerId, ownerNickname + DEFAULT_NAME_SUFFIX);
    }

    /** 섬 하나의 최대 인원 (섬장 포함, specs/island.md). */
    public static final int MAX_MEMBERS = 6;

    public boolean isOwnedBy(Long userId) {
        return ownerId.equals(userId);
    }

    /** 섬 테마를 바꾼다. null이면 기본 테마. 가진 테마인지는 부르는 쪽이 확인한다. */
    public void applyTheme(Long themeItemId) {
        this.themeItemId = themeItemId;
    }
}

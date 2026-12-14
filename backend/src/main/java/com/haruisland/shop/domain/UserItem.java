package com.haruisland.shop.domain;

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

/** 회원이 가진 아이템. 산 시각은 created_at. 착용·배치 상태는 아바타·섬 꾸미기를 설계할 때 추가한다. */
@Entity
@Table(name = "user_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserItem extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private Long itemId;

    private UserItem(Long userId, Long itemId) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.itemId = Objects.requireNonNull(itemId, "itemId");
    }

    /** 아이템을 산 회원의 보유 기록. */
    public static UserItem of(Long userId, Long itemId) {
        return new UserItem(userId, itemId);
    }
}

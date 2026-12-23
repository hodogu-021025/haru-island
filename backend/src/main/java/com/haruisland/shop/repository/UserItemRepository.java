package com.haruisland.shop.repository;

import com.haruisland.shop.domain.UserItem;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserItemRepository extends JpaRepository<UserItem, Long> {

    /** 그 회원이 가진 아이템 id. 아이템 목록에서 "가진 것" 표시에 쓴다. */
    @Query("SELECT ui.itemId FROM UserItem ui WHERE ui.userId = :userId")
    Set<Long> findItemIdsByUserId(@Param("userId") Long userId);

    /** 그 회원의 보유 기록, 최근에 산 것부터. */
    List<UserItem> findByUserIdOrderByIdDesc(Long userId);

    boolean existsByUserIdAndItemId(Long userId, Long itemId);

    /**
     * 그 회원의 보유 아이템을 한 번의 DELETE로 지운다 (탈퇴).
     *
     * <p>{@code clearAutomatically}를 켜지 않는다. 탈퇴 트랜잭션 안에서 불리므로, 영속성 컨텍스트를 비우면 부르는 쪽이 들고 있던 엔티티(탈퇴하는
     * {@code User} 등)까지 떨어져 나가 그 뒤의 변경이 저장되지 않는다.
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM UserItem ui WHERE ui.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    /** 그 회원이 그 아이템을 가졌고, 그 아이템이 섬 테마인지. 판매를 끝낸 테마도 이미 샀으면 true다. */
    @Query("SELECT COUNT(ui) > 0 FROM UserItem ui JOIN Item i ON i.id = ui.itemId"
            + " WHERE ui.userId = :userId AND ui.itemId = :itemId"
            + " AND i.type = com.haruisland.shop.domain.ItemType.THEME")
    boolean ownsTheme(@Param("userId") Long userId, @Param("itemId") Long itemId);

    /** 그 회원이 그 이름의 캐릭터나 펫을 가졌는지. 이름은 캐릭터({@code character-})와 펫({@code animal-})끼리 겹치지 않는다. */
    @Query("SELECT COUNT(ui) > 0 FROM UserItem ui JOIN Item i ON i.id = ui.itemId"
            + " WHERE ui.userId = :userId AND i.assetKey = :assetKey"
            + " AND i.type IN (com.haruisland.shop.domain.ItemType.CHARACTER, com.haruisland.shop.domain.ItemType.PET)")
    boolean ownsAvatarItem(@Param("userId") Long userId, @Param("assetKey") String assetKey);
}

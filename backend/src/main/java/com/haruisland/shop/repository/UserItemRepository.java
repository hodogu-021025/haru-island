package com.haruisland.shop.repository;

import com.haruisland.shop.domain.UserItem;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserItemRepository extends JpaRepository<UserItem, Long> {

    /** 그 회원이 가진 아이템 id. 아이템 목록에서 "가진 것" 표시에 쓴다. */
    @Query("SELECT ui.itemId FROM UserItem ui WHERE ui.userId = :userId")
    Set<Long> findItemIdsByUserId(@Param("userId") Long userId);

    boolean existsByUserIdAndItemId(Long userId, Long itemId);

    /** 그 회원의 보유 아이템을 한 번의 DELETE로 지운다 (탈퇴). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserItem ui WHERE ui.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}

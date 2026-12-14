package com.haruisland.island.repository;

import com.haruisland.island.domain.Island;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IslandRepository extends JpaRepository<Island, Long> {

    /** 섬 행을 잠그고 읽는다. 초대·수락·나가기·내보내기는 이것부터 부른다 (specs/island.md "동시 처리"). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Island i where i.id = :islandId")
    Optional<Island> findByIdForUpdate(@Param("islandId") Long islandId);

    Optional<Island> findByOwnerId(Long ownerId);

    /** 섬 행을 지운다. 소속·초대·링크·일정·여행·채팅은 DB의 ON DELETE CASCADE로 함께 지워진다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Island i where i.id = :islandId")
    int deleteByIdInBulk(@Param("islandId") Long islandId);
}

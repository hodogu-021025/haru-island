package com.haruisland.island.repository;

import com.haruisland.island.domain.IslandMember;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IslandMemberRepository extends JpaRepository<IslandMember, Long> {

    boolean existsByIslandIdAndUserId(Long islandId, Long userId);

    @Query("select m.userId from IslandMember m where m.island.id = :islandId")
    List<Long> findUserIdsByIslandId(@Param("islandId") Long islandId);
}

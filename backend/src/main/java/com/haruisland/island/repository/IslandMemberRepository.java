package com.haruisland.island.repository;

import com.haruisland.island.domain.IslandMember;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IslandMemberRepository extends JpaRepository<IslandMember, Long> {

    boolean existsByIslandIdAndUserId(Long islandId, Long userId);
}

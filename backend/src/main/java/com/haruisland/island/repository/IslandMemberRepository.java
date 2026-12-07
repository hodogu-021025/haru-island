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

    /** 그 회원의 소속과 섬을 한 번에 읽는다 (최대 2줄). */
    @Query("select m from IslandMember m join fetch m.island where m.userId = :userId")
    List<IslandMember> findWithIslandByUserId(@Param("userId") Long userId);

    /** 그 섬의 소속과 회원을 한 번에 읽는다. 들어온 순서대로. */
    @Query("select new com.haruisland.island.repository.MemberWithUser(m, u)"
            + " from IslandMember m join User u on u.id = m.userId"
            + " where m.island.id = :islandId order by m.id")
    List<MemberWithUser> findWithUserByIslandId(@Param("islandId") Long islandId);

    /** 그 회원이 지금 속한 섬 수 (섬장인 섬 포함). {@code (user_id, role)} unique 인덱스로 센다. */
    long countByUserId(Long userId);
}

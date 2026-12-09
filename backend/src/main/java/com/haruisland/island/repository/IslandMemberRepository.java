package com.haruisland.island.repository;

import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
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

    /** 섬 인원 (섬장 포함). */
    long countByIslandId(Long islandId);

    /** 여러 섬의 인원을 한 번에 센다 (받은 초대 목록). 섬마다 [섬 id, 인원]. 인원이 0인 섬은 없다 (섬장이 늘 있음). */
    @Query("select m.island.id, count(m) from IslandMember m where m.island.id in :islandIds group by m.island.id")
    List<Object[]> countByIslandIds(@Param("islandIds") Collection<Long> islandIds);

    /** 그 회원이 그 역할로 속한 섬이 있는지. MEMBER면 "다른 섬에 속해 있음". */
    boolean existsByUserIdAndRole(Long userId, IslandRole role);

    /** 그 회원의 내 섬에 섬원(섬장 말고)이 있는지. */
    @Query("select count(m) > 0 from IslandMember m"
            + " where m.island.ownerId = :userId and m.role = com.haruisland.island.domain.IslandRole.MEMBER")
    boolean ownIslandHasMembers(@Param("userId") Long userId);

    /** 그 회원이 지금 속한 섬 수 (섬장인 섬 포함). {@code (user_id, role)} unique 인덱스로 센다. */
    long countByUserId(Long userId);

    Optional<IslandMember> findByIslandIdAndUserId(Long islandId, Long userId);
}

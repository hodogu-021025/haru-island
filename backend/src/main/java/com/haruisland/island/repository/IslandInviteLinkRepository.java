package com.haruisland.island.repository;

import com.haruisland.island.domain.IslandInviteLink;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IslandInviteLinkRepository extends JpaRepository<IslandInviteLink, Long> {

    /** 섬의 폐기되지 않은 링크 (만료됐을 수 있음). 부분 unique 인덱스 때문에 최대 1개. */
    @Query("select l from IslandInviteLink l where l.island.id = :islandId and l.revoked = false")
    Optional<IslandInviteLink> findActive(@Param("islandId") Long islandId);

    /** 토큰 해시로 찾는다. 섬도 함께 읽는다. */
    @Query("select l from IslandInviteLink l join fetch l.island where l.tokenHash = :tokenHash")
    Optional<IslandInviteLink> findByTokenHash(@Param("tokenHash") String tokenHash);

    /** 링크가 가리키는 섬과 만든 사람. 엔티티를 영속성 컨텍스트에 올리지 않아야 뒤의 잠금 조회가 최신 값을 읽는다. */
    @Query("select new com.haruisland.island.repository.InviteLinkRef(l.id, l.island.id, l.creatorId)"
            + " from IslandInviteLink l where l.tokenHash = :tokenHash")
    Optional<InviteLinkRef> findRefByTokenHash(@Param("tokenHash") String tokenHash);

    /** 수락 처리에서 섬·회원을 잠근 뒤 링크 행도 잠그고 다시 읽는다. 그 사이 폐기됐을 수 있다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from IslandInviteLink l where l.id = :linkId")
    Optional<IslandInviteLink> findByIdForUpdate(@Param("linkId") Long linkId);

    /** 그 사람이 섬장인 섬의 링크를 모두 폐기한다. 다른 섬의 섬원이 되면 초대를 보낼 수 없으므로. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update IslandInviteLink l set l.revoked = true, l.updatedAt = :now where l.revoked = false"
            + " and l.island.id in (select i.id from Island i where i.ownerId = :ownerId)")
    int revokeAllOfOwner(@Param("ownerId") Long ownerId, @Param("now") Instant now);
}

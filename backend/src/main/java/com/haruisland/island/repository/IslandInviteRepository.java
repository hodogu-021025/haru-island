package com.haruisland.island.repository;

import com.haruisland.island.domain.IslandInvite;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IslandInviteRepository extends JpaRepository<IslandInvite, Long> {

    /** 같은 섬이 같은 사람에게 보낸 대기 중 초대 (만료됐을 수 있음). 부분 unique 인덱스 때문에 최대 1개. */
    @Query("select i from IslandInvite i where i.island.id = :islandId and i.inviteeId = :inviteeId"
            + " and i.status = com.haruisland.island.domain.InviteStatus.PENDING")
    Optional<IslandInvite> findPending(@Param("islandId") Long islandId, @Param("inviteeId") Long inviteeId);

    /** 섬이 보낸, 아직 유효한 초대와 받는 사람. 보낸 순서대로. */
    @Query("select new com.haruisland.island.repository.InviteWithUser(i, u)"
            + " from IslandInvite i join User u on u.id = i.inviteeId"
            + " where i.island.id = :islandId and i.status = com.haruisland.island.domain.InviteStatus.PENDING"
            + " and i.expiresAt > :now order by i.id")
    List<InviteWithUser> findValidSentWithInvitee(@Param("islandId") Long islandId, @Param("now") Instant now);

    /** 내가 받은, 아직 유효한 초대와 보낸 사람. 받은 순서대로. 섬 이름을 쓰므로 섬도 함께 읽는다 (초대마다 따로 읽지 않게). */
    @Query("select new com.haruisland.island.repository.InviteWithUser(i, u)"
            + " from IslandInvite i join fetch i.island join User u on u.id = i.inviterId"
            + " where i.inviteeId = :inviteeId and i.status = com.haruisland.island.domain.InviteStatus.PENDING"
            + " and i.expiresAt > :now order by i.id")
    List<InviteWithUser> findValidReceivedWithInviter(@Param("inviteeId") Long inviteeId, @Param("now") Instant now);

    /** 수락 처리에서 섬·회원을 잠근 뒤 초대 행도 잠그고 다시 읽는다. 그 사이 취소·수락됐을 수 있다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from IslandInvite i where i.id = :inviteId")
    Optional<IslandInvite> findByIdForUpdate(@Param("inviteId") Long inviteId);

    /** 초대가 가리키는 섬과 보낸 사람. 잠글 대상을 정하려고 먼저 읽는다. */
    @Query("select new com.haruisland.island.repository.InviteRef(i.id, i.island.id, i.inviterId, i.inviteeId)"
            + " from IslandInvite i where i.id = :inviteId")
    Optional<InviteRef> findRef(@Param("inviteId") Long inviteId);

    /** 그 사람이 보낸 대기 중 초대를 모두 취소한다. 다른 섬의 섬원이 되면 초대를 보낼 수 없으므로. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update IslandInvite i set i.status = com.haruisland.island.domain.InviteStatus.CANCELED, i.updatedAt = :now"
            + " where i.inviterId = :inviterId and i.status = com.haruisland.island.domain.InviteStatus.PENDING")
    int cancelPendingSentBy(@Param("inviterId") Long inviterId, @Param("now") Instant now);

    /** 그 사람이 받은 대기 중 초대를 모두 취소한다. 탈퇴하면 받을 사람이 없으므로. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update IslandInvite i set i.status = com.haruisland.island.domain.InviteStatus.CANCELED, i.updatedAt = :now"
            + " where i.inviteeId = :inviteeId and i.status = com.haruisland.island.domain.InviteStatus.PENDING")
    int cancelPendingReceivedBy(@Param("inviteeId") Long inviteeId, @Param("now") Instant now);
}

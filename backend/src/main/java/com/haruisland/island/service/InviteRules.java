package com.haruisland.island.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.SecurityErrorCode;
import com.haruisland.island.domain.Island;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.repository.IslandInviteLinkRepository;
import com.haruisland.island.repository.IslandInviteRepository;
import com.haruisland.island.repository.IslandMemberRepository;
import com.haruisland.island.repository.IslandRepository;
import com.haruisland.island.repository.IslandUserRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 닉네임 초대와 초대 링크가 함께 쓰는 검사와 섬 들어가기 (specs/island.md "수락할 때 검사").
 *
 * <p>트랜잭션은 부르는 쪽이 연다. 수락 검사는 섬 행과 두 사람의 회원 행을 잠근 뒤에 불러야 한다 ("동시 처리").
 */
@Component
@RequiredArgsConstructor
class InviteRules {

    private final IslandRepository islandRepository;
    private final IslandMemberRepository memberRepository;
    private final IslandInviteRepository inviteRepository;
    private final IslandInviteLinkRepository linkRepository;
    private final IslandUserRepository userRepository;

    /** 섬장이 아니거나 없는 섬이면 403 NOT_ISLAND_OWNER (섬 번호의 존재 여부를 숨긴다). */
    void requireOwner(Long islandId, Long userId) {
        boolean owner = islandRepository
                .findById(islandId)
                .map(island -> island.isOwnedBy(userId))
                .orElse(false);
        if (!owner) {
            throw new BusinessException(IslandErrorCode.NOT_ISLAND_OWNER);
        }
    }

    /** 섬장인지 확인하고 섬 행을 잠근다. */
    Island lockOwnedIsland(Long islandId, Long userId) {
        requireOwner(islandId, userId);
        return islandRepository
                .findByIdForUpdate(islandId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.NOT_ISLAND_OWNER));
    }

    /** 초대를 보낼 수 있는지: 내가 다른 섬에 속하지 않았는지(409 INVITE_NOT_ALLOWED). */
    void checkCanSend(Long userId) {
        if (belongsToOtherIsland(userId)) {
            throw new BusinessException(IslandErrorCode.INVITE_NOT_ALLOWED);
        }
    }

    /**
     * 초대·링크가 유효하다고 확인한 뒤의 수락 검사. 받는 사람이 탈퇴했는지(401 ACCESS_TOKEN_INVALID), 섬 인원(409 ISLAND_FULL), 내가 이미 이 섬에 있는지(409 INVITEE_UNAVAILABLE), 다른
     * 섬 소속(409 ISLAND_LIMIT_EXCEEDED), 내 섬의 섬원(409 OWNER_HAS_MEMBERS), 초대한 사람이 아직 섬장이고 다른 섬에 속하지 않았는지(410
     * INVITE_EXPIRED).
     */
    void checkCanJoin(Island island, Long inviterId, Long userId) {
        if (userRepository.isWithdrawn(userId)) {
            // 탈퇴와 겹친 수락: 필터를 지난 뒤 탈퇴가 커밋되면 토큰 막기로는 못 막는다 (#173). 다른 곳처럼 로그인하지 않은 것으로 답한다.
            throw new BusinessException(SecurityErrorCode.ACCESS_TOKEN_INVALID);
        }
        if (memberRepository.countByIslandId(island.getId()) >= Island.MAX_MEMBERS) {
            throw new BusinessException(IslandErrorCode.ISLAND_FULL);
        }
        if (memberRepository.existsByIslandIdAndUserId(island.getId(), userId)) {
            // 섬장·섬원이 링크를 열었거나, 링크로 먼저 들어온 뒤 닉네임 초대를 수락한 경우. 초대할 수 없다는 기본 문구 대신 알맞게 알린다.
            throw new BusinessException(IslandErrorCode.INVITEE_UNAVAILABLE, "이미 이 섬의 멤버입니다");
        }
        if (belongsToOtherIsland(userId)) {
            throw new BusinessException(IslandErrorCode.ISLAND_LIMIT_EXCEEDED);
        }
        if (memberRepository.ownIslandHasMembers(userId)) {
            throw new BusinessException(IslandErrorCode.OWNER_HAS_MEMBERS);
        }
        if (!island.isOwnedBy(inviterId) || belongsToOtherIsland(inviterId)) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
    }

    /**
     * 섬원으로 넣고, 내가 보낸 대기 중 초대와 내 섬의 링크를 모두 무효로 한다 (섬원은 초대를 보낼 수 없으므로).
     *
     * <p>일괄 변경이라 영속성 컨텍스트를 비운다. 부르는 쪽의 다른 변경(초대 수락 표시 등)은 이보다 먼저 한다.
     */
    void join(Island island, Long userId, Instant now) {
        memberRepository.save(IslandMember.memberOf(island, userId));
        inviteRepository.cancelPendingSentBy(userId, now);
        linkRepository.revokeAllOfOwner(userId, now);
    }

    /** 다른 사람의 섬에 섬원으로 속해 있는지. */
    boolean belongsToOtherIsland(Long userId) {
        return memberRepository.existsByUserIdAndRole(userId, IslandRole.MEMBER);
    }

    /** "혼자" 상태인지: 다른 섬 소속이 없고 내 섬에 섬원도 없다. */
    boolean canJoinAnotherIsland(Long userId) {
        return !belongsToOtherIsland(userId) && !memberRepository.ownIslandHasMembers(userId);
    }
}

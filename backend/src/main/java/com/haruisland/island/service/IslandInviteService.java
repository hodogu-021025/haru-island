package com.haruisland.island.service;

import com.haruisland.auth.domain.User;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.text.Nicknames;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.domain.Island;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.domain.IslandInvite;
import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.dto.MyIslandResponse;
import com.haruisland.island.dto.ReceivedInviteListResponse;
import com.haruisland.island.dto.ReceivedInviteResponse;
import com.haruisland.island.dto.SentInviteListResponse;
import com.haruisland.island.dto.SentInviteResponse;
import com.haruisland.island.repository.InviteRef;
import com.haruisland.island.repository.InviteWithUser;
import com.haruisland.island.repository.IslandInviteRepository;
import com.haruisland.island.repository.IslandMemberCount;
import com.haruisland.island.repository.IslandMemberRepository;
import com.haruisland.island.repository.IslandRepository;
import com.haruisland.island.repository.IslandUserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 닉네임 초대: 보내기, 보낸 목록, 취소, 받은 목록, 수락, 거절 (specs/island.md "초대 흐름").
 *
 * <p>보내기·수락은 섬 행을 먼저, 이어서 관련된 두 사람의 회원 행을 id 순서대로 잠근 뒤 검사하고 저장한다 ("동시 처리"). 그래서 5명인 섬에 두
 * 사람이 동시에 수락해도 한 명만 들어가고, 한 사람이 동시에 두 섬에 들어갈 수 없다.
 */
@Service
@RequiredArgsConstructor
public class IslandInviteService {

    private final IslandRepository islandRepository;
    private final IslandMemberRepository memberRepository;
    private final IslandInviteRepository inviteRepository;
    private final IslandUserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final AppTime appTime;

    // ---------------------------------------------------------------- 보내는 쪽 (섬장)

    /**
     * 닉네임으로 초대한다. 같은 사람에게 이미 유효한 초대를 보냈으면 그 초대를 그대로 돌려준다.
     *
     * <p>검사: 섬장인지(403 NOT_ISLAND_OWNER), 닉네임의 회원이 있는지(404 USER_NOT_FOUND), 내가 다른 섬에 속하지 않았는지(409
     * INVITE_NOT_ALLOWED), 섬 인원이 6명 미만인지(409 ISLAND_FULL), 받는 사람이 "혼자" 상태인지(409 INVITEE_UNAVAILABLE).
     */
    @Transactional
    public SentInviteResponse invite(Long islandId, Long userId, String nickname) {
        Island island = lockOwnedIsland(islandId, userId);
        User invitee = userRepository
                .findByNicknameIgnoreCase(Nicknames.normalize(nickname))
                .orElseThrow(() -> new BusinessException(IslandErrorCode.USER_NOT_FOUND));
        userRepository.lockAll(List.of(userId, invitee.getId()));

        if (belongsToOtherIsland(userId)) {
            throw new BusinessException(IslandErrorCode.INVITE_NOT_ALLOWED);
        }
        if (memberRepository.countByIslandId(islandId) >= Island.MAX_MEMBERS) {
            throw new BusinessException(IslandErrorCode.ISLAND_FULL);
        }
        if (invitee.getId().equals(userId) || !canJoinAnotherIsland(invitee.getId())) {
            // 나 자신, 이미 이 섬의 섬원(다른 섬 소속으로 걸림), 내 섬에 섬원이 있는 사람 모두 여기서 걸린다.
            throw new BusinessException(IslandErrorCode.INVITEE_UNAVAILABLE);
        }

        Instant now = appTime.now();
        Optional<IslandInvite> pending = inviteRepository.findPending(islandId, invitee.getId());
        if (pending.isPresent() && pending.get().isValidAt(now)) {
            return new SentInviteResponse(
                    pending.get().getId(),
                    invitee.getId(),
                    invitee.displayName(),
                    pending.get().getExpiresAt());
        }
        pending.ifPresent(expired -> {
            expired.expire();
            // 부분 unique 인덱스(대기 중 1개) 때문에 새 초대를 넣기 전에 먼저 반영한다.
            inviteRepository.flush();
        });

        IslandInvite invite = inviteRepository.save(IslandInvite.create(island, userId, invitee.getId(), now));
        String inviterNickname =
                userRepository.findById(userId).map(User::displayName).orElse(null);
        events.publishEvent(new InviteSentEvent(
                invite.getId(), invitee.getId(), islandId, island.getName(), inviterNickname, invite.getExpiresAt()));
        return new SentInviteResponse(invite.getId(), invitee.getId(), invitee.displayName(), invite.getExpiresAt());
    }

    /** 섬이 보낸 대기 중 초대 (만료된 것 제외). 섬장만. */
    @Transactional(readOnly = true)
    public SentInviteListResponse sentInvites(Long islandId, Long userId) {
        requireOwner(islandId, userId);
        List<SentInviteResponse> items = inviteRepository.findValidSentWithInvitee(islandId, appTime.now()).stream()
                .map(SentInviteResponse::from)
                .toList();
        return new SentInviteListResponse(items);
    }

    /** 대기 중 초대를 취소한다. 섬장만. 이미 처리됐거나 만료된 초대면 410 INVITE_EXPIRED. */
    @Transactional
    public void cancel(Long islandId, Long inviteId, Long userId) {
        requireOwner(islandId, userId);
        IslandInvite invite = inviteRepository
                .findByIdForUpdate(inviteId)
                .filter(found -> found.getIsland().getId().equals(islandId))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        // 대기 중이어도 만료 시각이 지났으면 이미 끝난 초대다 (specs/errors.md INVITE_EXPIRED: 만료·취소·폐기).
        if (!invite.isValidAt(appTime.now())) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
        invite.cancel();
    }

    // ---------------------------------------------------------------- 받는 쪽

    /** 내가 받은 대기 중 초대 (만료된 것 제외). */
    @Transactional(readOnly = true)
    public ReceivedInviteListResponse receivedInvites(Long userId) {
        List<InviteWithUser> rows = inviteRepository.findValidReceivedWithInviter(userId, appTime.now());
        // 섬 인원은 섬마다 세지 않고 한 번에 센다 (초대 N개면 쿼리 N개가 더 나가지 않게).
        Map<Long, Long> memberCounts = memberCountsOf(
                rows.stream().map(row -> row.invite().getIsland().getId()).collect(Collectors.toSet()));
        List<ReceivedInviteResponse> items =
                rows.stream().map(row -> toReceived(row, memberCounts)).toList();
        return new ReceivedInviteListResponse(items);
    }

    /**
     * 초대를 수락해 그 섬의 섬원이 된다. 수락하면 내가 보낸 대기 중 초대는 모두 취소된다 (섬원은 초대를 보낼 수 없으므로).
     *
     * <p>검사 순서 (specs/island.md "수락할 때 검사"): 초대가 유효한지(410 INVITE_EXPIRED), 섬 인원이 6명 미만인지(409 ISLAND_FULL),
     * 내가 다른 섬에 속하지 않았는지(409 ISLAND_LIMIT_EXCEEDED), 내 섬에 섬원이 없는지(409 OWNER_HAS_MEMBERS), 초대한 사람이 아직 섬장이고
     * 다른 섬에 속하지 않았는지(410 INVITE_EXPIRED).
     */
    @Transactional
    public MyIslandResponse accept(Long inviteId, Long userId) {
        InviteRef ref = findMyInvite(inviteId, userId);
        Island island = islandRepository
                .findByIdForUpdate(ref.islandId())
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));
        userRepository.lockAll(List.of(ref.inviterId(), userId));
        IslandInvite invite = inviteRepository
                .findByIdForUpdate(inviteId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));

        Instant now = appTime.now();
        if (!invite.isValidAt(now)) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
        if (memberRepository.countByIslandId(island.getId()) >= Island.MAX_MEMBERS) {
            throw new BusinessException(IslandErrorCode.ISLAND_FULL);
        }
        if (belongsToOtherIsland(userId)) {
            throw new BusinessException(IslandErrorCode.ISLAND_LIMIT_EXCEEDED);
        }
        if (memberRepository.ownIslandHasMembers(userId)) {
            throw new BusinessException(IslandErrorCode.OWNER_HAS_MEMBERS);
        }
        if (!island.isOwnedBy(invite.getInviterId()) || belongsToOtherIsland(invite.getInviterId())) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }

        memberRepository.save(IslandMember.memberOf(island, userId));
        invite.accept();
        MyIslandResponse joined = new MyIslandResponse(island.getId(), island.getName(), IslandRole.MEMBER);
        // 일괄 변경이라 영속성 컨텍스트를 비운다. 위의 변경을 먼저 반영한 뒤 마지막에 부른다.
        inviteRepository.cancelPendingSentBy(userId, now);
        return joined;
    }

    /** 초대를 거절한다. 이미 처리됐거나 만료된 초대면 410 INVITE_EXPIRED. */
    @Transactional
    public void decline(Long inviteId, Long userId) {
        findMyInvite(inviteId, userId);
        IslandInvite invite = inviteRepository
                .findByIdForUpdate(inviteId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));
        // 대기 중이어도 만료 시각이 지났으면 이미 끝난 초대다 (specs/errors.md INVITE_EXPIRED: 만료·취소·폐기).
        if (!invite.isValidAt(appTime.now())) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
        invite.decline();
    }

    // ---------------------------------------------------------------- 내부

    /** 섬장이 아니거나 없는 섬이면 403 NOT_ISLAND_OWNER (섬 번호의 존재 여부를 숨긴다). */
    private void requireOwner(Long islandId, Long userId) {
        boolean owner = islandRepository
                .findById(islandId)
                .map(island -> island.isOwnedBy(userId))
                .orElse(false);
        if (!owner) {
            throw new BusinessException(IslandErrorCode.NOT_ISLAND_OWNER);
        }
    }

    private Island lockOwnedIsland(Long islandId, Long userId) {
        requireOwner(islandId, userId);
        return islandRepository
                .findByIdForUpdate(islandId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.NOT_ISLAND_OWNER));
    }

    /** 받는 사람이 나인 초대. 남의 초대거나 없으면 404 (초대 번호의 존재 여부를 숨긴다). */
    private InviteRef findMyInvite(Long inviteId, Long userId) {
        return inviteRepository
                .findRef(inviteId)
                .filter(ref -> ref.inviteeId().equals(userId))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    /** 다른 사람의 섬에 섬원으로 속해 있는지. */
    private boolean belongsToOtherIsland(Long userId) {
        return memberRepository.existsByUserIdAndRole(userId, IslandRole.MEMBER);
    }

    /** "혼자" 상태인지: 다른 섬 소속이 없고 내 섬에 섬원도 없다. */
    private boolean canJoinAnotherIsland(Long userId) {
        return !belongsToOtherIsland(userId) && !memberRepository.ownIslandHasMembers(userId);
    }

    private Map<Long, Long> memberCountsOf(Set<Long> islandIds) {
        if (islandIds.isEmpty()) {
            return Map.of();
        }
        return memberRepository.countByIslandIds(islandIds).stream()
                .collect(Collectors.toMap(IslandMemberCount::islandId, IslandMemberCount::count));
    }

    private ReceivedInviteResponse toReceived(InviteWithUser row, Map<Long, Long> memberCounts) {
        IslandInvite invite = row.invite();
        Island island = invite.getIsland();
        return new ReceivedInviteResponse(
                invite.getId(),
                island.getId(),
                island.getName(),
                row.user().displayName(),
                memberCounts.getOrDefault(island.getId(), 0L),
                invite.getExpiresAt());
    }
}

package com.haruisland.island.service;

import com.haruisland.auth.domain.User;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.text.Nicknames;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.domain.Island;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.domain.IslandInvite;
import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.dto.InviteLinkSummary;
import com.haruisland.island.dto.MyIslandResponse;
import com.haruisland.island.dto.ReceivedInviteListResponse;
import com.haruisland.island.dto.ReceivedInviteResponse;
import com.haruisland.island.dto.SentInviteListResponse;
import com.haruisland.island.dto.SentInviteResponse;
import com.haruisland.island.repository.InviteBlockStore;
import com.haruisland.island.repository.InviteRef;
import com.haruisland.island.repository.InviteWithUser;
import com.haruisland.island.repository.IslandInviteLinkRepository;
import com.haruisland.island.repository.IslandInviteRepository;
import com.haruisland.island.repository.IslandMemberRepository;
import com.haruisland.island.repository.IslandRepository;
import com.haruisland.island.repository.IslandUserRepository;
import com.haruisland.shop.ShopFacade;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 닉네임 초대: 보내기, 보낸 목록, 취소, 받은 목록, 수락, 거절, 차단 (specs/island.md "초대 흐름", "초대 차단").
 *
 * <p>보내기·수락은 섬 행을 먼저, 이어서 관련된 두 사람의 회원 행을 id 순서대로 잠근 뒤 검사하고 저장한다 ("동시 처리"). 그래서 5명인 섬에 두
 * 사람이 동시에 수락해도 한 명만 들어가고, 한 사람이 동시에 두 섬에 들어갈 수 없다.
 */
@Service
@RequiredArgsConstructor
public class IslandInviteService {

    /** 닉네임 초대 호출 제한의 이름 (Redis 키 {@code rate:invite:user:{id}}). */
    private static final String RATE_LIMIT_NAME = "invite";

    private final IslandRepository islandRepository;
    private final IslandMemberRepository memberRepository;
    private final IslandInviteRepository inviteRepository;
    private final IslandInviteLinkRepository linkRepository;
    private final IslandUserRepository userRepository;
    private final InviteRules rules;
    private final ApplicationEventPublisher events;
    private final AppTime appTime;
    private final ShopFacade shopFacade;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;
    private final InviteBlockStore blockStore;

    // ---------------------------------------------------------------- 보내는 쪽 (섬장)

    /**
     * 닉네임으로 초대한다. 같은 사람에게 이미 유효한 초대를 보냈으면 그 초대를 그대로 돌려준다.
     *
     * <p>검사: 섬장인지(403 NOT_ISLAND_OWNER), 닉네임의 회원이 있는지(404 USER_NOT_FOUND), 내가 다른 섬에 속하지 않았는지(409
     * INVITE_NOT_ALLOWED), 섬 인원이 6명 미만인지(409 ISLAND_FULL), 받는 사람이 "혼자" 상태이고 이 섬의 초대를 차단하지 않았는지(409
     * INVITEE_UNAVAILABLE. 차단당한 것을 알리지 않으려고 "혼자"가 아닐 때와 같은 답을 준다).
     *
     * <p>새 초대를 만들 때만 사용자당 1분에 10회로 센다(넘으면 429 TOO_MANY_REQUESTS, specs/rate-limit.md). 받는 사람에게 알림이
     * 가는 것은 새 초대뿐이라 알림이 쏟아지는 것을 막는다. 404·409와 이미 보낸 초대를 돌려줄 때는 세지 않는다 (ReportService와 같은 이유).
     */
    @Transactional
    public SentInviteResponse invite(Long islandId, Long userId, String nickname) {
        Island island = rules.lockOwnedIsland(islandId, userId);
        User invitee = userRepository
                .findByNicknameIgnoreCase(Nicknames.normalize(nickname))
                .orElseThrow(() -> new BusinessException(IslandErrorCode.USER_NOT_FOUND));
        userRepository.lockAll(List.of(userId, invitee.getId()));

        rules.checkCanSend(userId);
        if (memberRepository.countByIslandId(islandId) >= Island.MAX_MEMBERS) {
            throw new BusinessException(IslandErrorCode.ISLAND_FULL);
        }
        if (invitee.getId().equals(userId) || !rules.canJoinAnotherIsland(invitee.getId())) {
            // 나 자신, 이미 이 섬의 섬원(다른 섬 소속으로 걸림), 내 섬에 섬원이 있는 사람 모두 여기서 걸린다.
            throw new BusinessException(IslandErrorCode.INVITEE_UNAVAILABLE);
        }
        if (blockStore.isBlocked(islandId, invitee.getId())) {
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

        rateLimiter.checkUser(RATE_LIMIT_NAME, userId, rateLimits.invite());
        IslandInvite invite = inviteRepository.save(IslandInvite.create(island, userId, invitee.getId(), now));
        String inviterNickname =
                userRepository.findById(userId).map(User::displayName).orElse(null);
        events.publishEvent(new InviteSentEvent(
                invite.getId(), invitee.getId(), islandId, island.getName(), inviterNickname, invite.getExpiresAt()));
        return new SentInviteResponse(invite.getId(), invitee.getId(), invitee.displayName(), invite.getExpiresAt());
    }

    /** 섬이 보낸 대기 중 초대 (만료된 것 제외)와 지금 유효한 초대 링크. 섬장만. */
    @Transactional(readOnly = true)
    public SentInviteListResponse sentInvites(Long islandId, Long userId) {
        rules.requireOwner(islandId, userId);
        Instant now = appTime.now();
        List<SentInviteResponse> items = inviteRepository.findValidSentWithInvitee(islandId, now).stream()
                .map(SentInviteResponse::from)
                .toList();
        InviteLinkSummary link = linkRepository
                .findActive(islandId)
                .filter(found -> found.isValidAt(now))
                .map(InviteLinkSummary::from)
                .orElse(null);
        return new SentInviteListResponse(items, link);
    }

    /** 대기 중 초대를 취소한다. 섬장만. 이미 처리됐거나 만료된 초대면 410 INVITE_EXPIRED. */
    @Transactional
    public void cancel(Long islandId, Long inviteId, Long userId) {
        rules.requireOwner(islandId, userId);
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
        if (rows.isEmpty()) {
            return new ReceivedInviteListResponse(List.of());
        }
        // 섬마다 인원을 따로 세지 않고 한 번에 센다 (초대 수만큼 쿼리가 늘지 않게).
        Map<Long, Long> memberCounts = new HashMap<>();
        Set<Long> islandIds = new HashSet<>();
        for (InviteWithUser row : rows) islandIds.add(row.invite().getIsland().getId());
        for (Object[] count : memberRepository.countByIslandIds(islandIds)) {
            memberCounts.put((Long) count[0], (Long) count[1]);
        }
        List<ReceivedInviteResponse> items = rows.stream()
                .map(row -> toReceived(
                        row, memberCounts.getOrDefault(row.invite().getIsland().getId(), 0L)))
                .toList();
        return new ReceivedInviteListResponse(items);
    }

    /**
     * 초대를 수락해 그 섬의 섬원이 된다. 수락하면 내가 보낸 대기 중 초대와 내 섬의 링크는 모두 무효가 된다 (섬원은 초대를 보낼 수 없으므로).
     *
     * <p>검사 순서는 specs/island.md "수락할 때 검사": 초대가 유효한지(410 INVITE_EXPIRED), 이어서 {@link
     * InviteRules#checkCanJoin}.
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
        rules.checkCanJoin(island, invite.getInviterId(), userId);

        invite.accept();
        MyIslandResponse joined = new MyIslandResponse(
                island.getId(), island.getName(), IslandRole.MEMBER, shopFacade.themeName(island.getThemeItemId()));
        rules.join(island, userId, now);
        return joined;
    }

    /** 초대를 거절한다. 이미 처리됐거나 만료된 초대면 410 INVITE_EXPIRED. */
    @Transactional
    public void decline(Long inviteId, Long userId) {
        declineMine(inviteId, userId);
    }

    /**
     * 초대를 거절하고, 그 섬의 닉네임 초대를 {@link InviteBlockStore#DURATION} 동안 받지 않는다. 검사와 오류는 거절과 같다.
     *
     * <p>초대 링크는 받는 사람이 직접 여는 것이라 막지 않는다. 차단은 커밋 전에 쓰지만, 커밋이 실패해도 초대만 남고 차단은 해가 없다.
     */
    @Transactional
    public void block(Long inviteId, Long userId) {
        InviteRef ref = declineMine(inviteId, userId);
        blockStore.block(ref.islandId(), userId);
    }

    /** 내가 받은 초대를 거절하고, 그 초대를 돌려준다. */
    private InviteRef declineMine(Long inviteId, Long userId) {
        InviteRef ref = findMyInvite(inviteId, userId);
        IslandInvite invite = inviteRepository
                .findByIdForUpdate(inviteId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));
        // 대기 중이어도 만료 시각이 지났으면 이미 끝난 초대다 (specs/errors.md INVITE_EXPIRED: 만료·취소·폐기).
        if (!invite.isValidAt(appTime.now())) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
        invite.decline();
        return ref;
    }

    // ---------------------------------------------------------------- 내부

    /** 받는 사람이 나인 초대. 남의 초대거나 없으면 404 (초대 번호의 존재 여부를 숨긴다). */
    private InviteRef findMyInvite(Long inviteId, Long userId) {
        return inviteRepository
                .findRef(inviteId)
                .filter(ref -> ref.inviteeId().equals(userId))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    private ReceivedInviteResponse toReceived(InviteWithUser row, long memberCount) {
        IslandInvite invite = row.invite();
        Island island = invite.getIsland();
        return new ReceivedInviteResponse(
                invite.getId(),
                island.getId(),
                island.getName(),
                row.user().displayName(),
                memberCount,
                invite.getExpiresAt());
    }
}

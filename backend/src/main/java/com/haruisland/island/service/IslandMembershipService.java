package com.haruisland.island.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.island.IslandMemberRemovedEvent;
import com.haruisland.island.IslandMemberRemovedEvent.Reason;
import com.haruisland.island.domain.Island;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.repository.IslandMemberRepository;
import com.haruisland.island.repository.IslandRepository;
import com.haruisland.island.repository.IslandUserRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 섬 나가기 · 내보내기 (specs/island.md "나가기 · 내보내기").
 *
 * <p>초대 수락과 같은 순서(섬 행 → 두 사람의 회원 행을 id 순서대로)로 잠근 뒤 소속을 지운다. 그래서 같은 사람이 나가는 중에 섬장이 내보내거나,
 * 나가는 동시에 다른 섬 초대를 수락해도 한 쪽씩 차례로 처리된다. WebSocket 종료는 커밋 뒤에 {@link IslandMemberRemovedEvent}를 받는
 * 쪽이 한다.
 */
@Service
@RequiredArgsConstructor
public class IslandMembershipService {

    private final IslandRepository islandRepository;
    private final IslandMemberRepository memberRepository;
    private final IslandUserRepository userRepository;
    private final InviteRules rules;
    private final ApplicationEventPublisher events;

    /** 섬원이 섬에서 나간다. 멤버가 아니거나 없는 섬이면 403 NOT_ISLAND_MEMBER, 섬장이면 409 OWNER_CANNOT_LEAVE. */
    @Transactional
    public void leave(Long islandId, Long userId) {
        Island island = islandRepository
                .findByIdForUpdate(islandId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER));
        userRepository.lockAll(List.of(island.getOwnerId(), userId));
        IslandMember member = memberRepository
                .findByIslandIdAndUserId(islandId, userId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER));
        if (member.getRole() == IslandRole.OWNER) {
            throw new BusinessException(IslandErrorCode.OWNER_CANNOT_LEAVE);
        }
        memberRepository.delete(member);
        events.publishEvent(new IslandMemberRemovedEvent(islandId, userId, Reason.LEFT));
    }

    /** 섬장이 섬원을 내보낸다. 섬장만(403 NOT_ISLAND_OWNER), 그 섬의 섬원이 아니면(나 자신 포함) 404 NOT_FOUND. */
    @Transactional
    public void kick(Long islandId, Long targetId, Long userId) {
        rules.lockOwnedIsland(islandId, userId);
        userRepository.lockAll(List.of(userId, targetId));
        IslandMember member = memberRepository
                .findByIslandIdAndUserId(islandId, targetId)
                .filter(found -> found.getRole() == IslandRole.MEMBER)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        memberRepository.delete(member);
        events.publishEvent(new IslandMemberRemovedEvent(islandId, targetId, Reason.KICKED));
    }
}

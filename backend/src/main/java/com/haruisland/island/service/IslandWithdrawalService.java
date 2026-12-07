package com.haruisland.island.service;

import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandMemberRemovedEvent;
import com.haruisland.island.IslandMemberRemovedEvent.Reason;
import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.repository.IslandInviteRepository;
import com.haruisland.island.repository.IslandMemberRepository;
import com.haruisland.island.repository.IslandRepository;
import com.haruisland.island.repository.IslandUserRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴하는 회원의 섬 데이터를 정리한다 (specs/island.md "탈퇴하면").
 *
 * <ul>
 *   <li>섬원으로 속한 다른 섬에서는 나간다 (나가기와 같음, 남긴 일정·채팅은 "탈퇴한 사용자"로 남음).
 *   <li>내 섬은 지운다. 소속·초대·링크·일정·여행·채팅은 DB의 ON DELETE CASCADE로 함께 지워지고, 섬원은 각자 "혼자" 상태로 돌아간다.
 *   <li>내가 받은 대기 중 초대는 취소한다.
 * </ul>
 *
 * <p>섬 행을 id 순서대로 잠근 뒤 소속을 다시 읽는다. 그래서 탈퇴하는 동안 누가 내 섬에 들어오거나 나가도 빠뜨리지 않는다. 빠진 사람마다 {@link
 * IslandMemberRemovedEvent}를 발행하고, 실시간 기능이 커밋 뒤에 받아 연결을 정리한다.
 */
@Service
@RequiredArgsConstructor
public class IslandWithdrawalService {

    private final IslandRepository islandRepository;
    private final IslandMemberRepository memberRepository;
    private final IslandInviteRepository inviteRepository;
    private final IslandUserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final AppTime appTime;

    /** 탈퇴 트랜잭션 안에서만 부를 수 있다 (MANDATORY). 지울 것이 없으면 아무것도 하지 않으므로 여러 번 불러도 된다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteUserData(Long userId) {
        memberRepository.findWithIslandByUserId(userId).stream()
                .map(member -> member.getIsland().getId())
                .sorted()
                .forEach(islandRepository::findByIdForUpdate);
        userRepository.lockAll(List.of(userId));

        // 잠근 뒤에 다시 읽는다. 잠그기 전에 읽은 소속은 그 사이 바뀌었을 수 있다.
        for (IslandMember member : memberRepository.findWithIslandByUserId(userId)) {
            Long islandId = member.getIsland().getId();
            if (member.getRole() == IslandRole.MEMBER) {
                memberRepository.delete(member);
                events.publishEvent(new IslandMemberRemovedEvent(islandId, userId, Reason.LEFT));
            } else {
                memberRepository.findUserIdsByIslandId(islandId).stream()
                        .filter(memberId -> !memberId.equals(userId))
                        .forEach(memberId -> events.publishEvent(
                                new IslandMemberRemovedEvent(islandId, memberId, Reason.ISLAND_DELETED)));
            }
        }
        memberRepository.flush();
        islandRepository.findByOwnerId(userId).ifPresent(island -> islandRepository.deleteByIdInBulk(island.getId()));
        inviteRepository.cancelPendingReceivedBy(userId, appTime.now());
    }
}

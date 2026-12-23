package com.haruisland.island.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.island.OwnedIsland;
import com.haruisland.island.domain.Island;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.dto.IslandDetailResponse;
import com.haruisland.island.dto.IslandMemberResponse;
import com.haruisland.island.dto.MyIslandListResponse;
import com.haruisland.island.dto.MyIslandResponse;
import com.haruisland.island.repository.IslandMemberRepository;
import com.haruisland.island.repository.IslandRepository;
import com.haruisland.shop.ShopFacade;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class IslandService {

    private final IslandRepository islandRepository;
    private final IslandMemberRepository islandMemberRepository;
    private final ShopFacade shopFacade;

    /**
     * 내 섬과 섬장 소속을 만든다. 가입 이벤트를 받는 {@link IslandOnSignup}이 부른다. 회원 생성과 같은 트랜잭션이어야 하므로 이미 열린
     * 트랜잭션 안에서만 부를 수 있다 (MANDATORY).
     *
     * <p>같은 사람에게 두 번 부르면 uk_islands_owner_id 위반으로 실패하고, 가입 트랜잭션 전체가 롤백된다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Long createMyIsland(Long userId, String nickname) {
        Island island = islandRepository.save(Island.createFor(userId, nickname));
        islandMemberRepository.save(IslandMember.ownerOf(island));
        return island.getId();
    }

    @Transactional(readOnly = true)
    public void requireMember(Long islandId, Long userId) {
        // 없는 섬도 같은 403으로 답한다. 섬 번호가 있는지 없는지를 밖에서 알 수 없게 하기 위해서다.
        if (!isMember(islandId, userId)) {
            throw new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER);
        }
    }

    /** 그 섬의 멤버(섬장 포함)인지. 없는 섬이거나 번호가 null이면 false. */
    @Transactional(readOnly = true)
    public boolean isMember(Long islandId, Long userId) {
        return islandId != null && userId != null && islandMemberRepository.existsByIslandIdAndUserId(islandId, userId);
    }

    @Transactional(readOnly = true)
    public boolean isOwner(Long islandId, Long userId) {
        return islandRepository
                .findById(islandId)
                .map(island -> island.isOwnedBy(userId))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public Set<Long> memberIds(Long islandId) {
        return Set.copyOf(islandMemberRepository.findUserIdsByIslandId(islandId));
    }

    /** 그 섬에 적용한 테마의 이름. 기본 테마거나 없는 섬이면 null. */
    @Transactional(readOnly = true)
    public String themeName(Long islandId) {
        return islandRepository
                .findById(islandId)
                .map(island -> shopFacade.themeName(island.getThemeItemId()))
                .orElse(null);
    }

    /** 섬 정보와 멤버 목록. 섬 멤버만 볼 수 있다 (아니거나 없는 섬이면 403 NOT_ISLAND_MEMBER). */
    @Transactional(readOnly = true)
    public IslandDetailResponse getIsland(Long islandId, Long userId) {
        requireMember(islandId, userId);
        Island island = islandRepository
                .findById(islandId)
                .orElseThrow(() -> new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER));
        List<IslandMemberResponse> members = islandMemberRepository.findWithUserByIslandId(islandId).stream()
                .sorted(Comparator.comparing(row -> row.member().getRole() == IslandRole.OWNER ? 0 : 1))
                .map(IslandMemberResponse::from)
                .toList();
        return new IslandDetailResponse(
                island.getId(),
                island.getName(),
                island.getThemeItemId(),
                shopFacade.themeName(island.getThemeItemId()),
                members);
    }

    /** 내가 속한 섬 목록. 내 섬(OWNER)이 먼저 온다. 테마 이름은 섬마다 한 번 읽는다 (한 사람이 속하는 섬은 최대 2개). */
    @Transactional(readOnly = true)
    public MyIslandListResponse myIslands(Long userId) {
        List<MyIslandResponse> items = islandMemberRepository.findWithIslandByUserId(userId).stream()
                .sorted(Comparator.comparing(m -> m.getRole() == IslandRole.OWNER ? 0 : 1))
                .map(m -> MyIslandResponse.of(
                        m, shopFacade.themeName(m.getIsland().getThemeItemId())))
                .toList();
        return new MyIslandListResponse(items);
    }

    @Transactional(readOnly = true)
    public long countIslandsOf(Long userId) {
        return islandMemberRepository.countByUserId(userId);
    }

    /** 그 회원이 섬장인 내 섬의 이름과 섬장을 뺀 섬원 수. 내 섬이 없으면 비어 있다. */
    @Transactional(readOnly = true)
    public Optional<OwnedIsland> findOwnedIsland(Long userId) {
        return islandRepository
                .findByOwnerId(userId)
                .map(island ->
                        new OwnedIsland(island.getName(), islandMemberRepository.countByIslandId(island.getId()) - 1));
    }

    @Transactional(readOnly = true)
    public long countIslands() {
        return islandRepository.count();
    }

    /** 섬 번호 → 섬 이름. 없는(지워진) 섬은 빠진다. 한 번에 읽는다. */
    @Transactional(readOnly = true)
    public Map<Long, String> islandNames(Collection<Long> islandIds) {
        if (islandIds.isEmpty()) {
            return Map.of();
        }
        return islandRepository.findAllById(islandIds).stream()
                .collect(Collectors.toMap(Island::getId, Island::getName));
    }
}

package com.haruisland.island.service;

import com.haruisland.auth.domain.User;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.domain.InviteLinkToken;
import com.haruisland.island.domain.Island;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.domain.IslandInviteLink;
import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.dto.CreatedInviteLinkResponse;
import com.haruisland.island.dto.InviteLinkInfoResponse;
import com.haruisland.island.dto.MyIslandResponse;
import com.haruisland.island.repository.InviteLinkRef;
import com.haruisland.island.repository.IslandInviteLinkRepository;
import com.haruisland.island.repository.IslandMemberRepository;
import com.haruisland.island.repository.IslandRepository;
import com.haruisland.island.repository.IslandUserRepository;
import com.haruisland.shop.ShopFacade;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 초대 링크: 만들기, 폐기, 링크 정보, 링크로 수락 (specs/island.md "초대 흐름", "초대 링크 주의점").
 *
 * <p>없는 토큰, 만료·폐기된 링크는 모두 410 INVITE_EXPIRED로 같게 답한다. 링크가 있었는지 알려 주지 않기 위해서다.
 */
@Service
@RequiredArgsConstructor
public class IslandInviteLinkService {

    /** base64url로 적은 토큰보다 충분히 길다. 이보다 길면 찾아보지 않는다. */
    private static final int MAX_TOKEN_LENGTH = 64;

    private final IslandRepository islandRepository;
    private final IslandMemberRepository memberRepository;
    private final IslandInviteLinkRepository linkRepository;
    private final IslandUserRepository userRepository;
    private final InviteRules rules;
    private final AppTime appTime;
    private final ShopFacade shopFacade;

    /** 링크를 새로 만들고 이전 링크는 폐기한다. 섬장만, 다른 섬에 속해 있으면 409 INVITE_NOT_ALLOWED. */
    @Transactional
    public CreatedInviteLinkResponse create(Long islandId, Long userId) {
        Island island = rules.lockOwnedIsland(islandId, userId);
        userRepository.lockAll(List.of(userId));
        rules.checkCanSend(userId);

        linkRepository.findActive(islandId).ifPresent(previous -> {
            previous.revoke();
            // 부분 unique 인덱스(섬마다 폐기되지 않은 링크 1개) 때문에 새 링크를 넣기 전에 먼저 반영한다.
            linkRepository.flush();
        });
        InviteLinkToken token = InviteLinkToken.generate();
        IslandInviteLink link = linkRepository.save(IslandInviteLink.create(island, userId, token, appTime.now()));
        return new CreatedInviteLinkResponse(token.value(), link.getExpiresAt());
    }

    /** 지금 링크를 폐기한다. 섬장만. 링크가 없어도 성공으로 본다. */
    @Transactional
    public void revoke(Long islandId, Long userId) {
        rules.requireOwner(islandId, userId);
        linkRepository.findActive(islandId).ifPresent(IslandInviteLink::revoke);
    }

    /** 링크를 연 사람에게 보여 줄 섬 정보. */
    @Transactional(readOnly = true)
    public InviteLinkInfoResponse info(String token) {
        IslandInviteLink link = findByToken(token);
        if (!link.isValidAt(appTime.now())) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
        Island island = link.getIsland();
        String ownerNickname = userRepository
                .findById(island.getOwnerId())
                .map(User::displayName)
                .orElse(null);
        return new InviteLinkInfoResponse(
                island.getId(),
                island.getName(),
                ownerNickname,
                memberRepository.countByIslandId(island.getId()),
                link.getExpiresAt());
    }

    /**
     * 링크로 섬에 들어간다. 닉네임 초대 수락과 같은 순서로 잠그고 검사한다 ({@link InviteRules#checkCanJoin}). 링크는 여러 사람이 쓸 수 있으므로
     * 수락해도 그대로 둔다.
     */
    @Transactional
    public MyIslandResponse accept(String token, Long userId) {
        InviteLinkRef ref = linkRepository
                .findRefByTokenHash(hashOf(token))
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));
        Island island = islandRepository
                .findByIdForUpdate(ref.islandId())
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));
        userRepository.lockAll(List.of(ref.creatorId(), userId));
        IslandInviteLink link = linkRepository
                .findByIdForUpdate(ref.linkId())
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));

        Instant now = appTime.now();
        if (!link.isValidAt(now)) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
        rules.checkCanJoin(island, link.getCreatorId(), userId);

        MyIslandResponse joined = new MyIslandResponse(
                island.getId(), island.getName(), IslandRole.MEMBER, shopFacade.themeName(island.getThemeItemId()));
        rules.join(island, userId, now);
        return joined;
    }

    private IslandInviteLink findByToken(String token) {
        return linkRepository
                .findByTokenHash(hashOf(token))
                .orElseThrow(() -> new BusinessException(IslandErrorCode.INVITE_EXPIRED));
    }

    /** 너무 긴 토큰은 해시하지 않고 없는 토큰처럼 다룬다. */
    private static String hashOf(String token) {
        if (token == null || token.length() > MAX_TOKEN_LENGTH) {
            throw new BusinessException(IslandErrorCode.INVITE_EXPIRED);
        }
        return InviteLinkToken.hashOf(token);
    }
}

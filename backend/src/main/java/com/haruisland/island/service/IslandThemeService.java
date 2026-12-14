package com.haruisland.island.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.island.IslandThemeChangedEvent;
import com.haruisland.island.domain.Island;
import com.haruisland.shop.ShopFacade;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 섬 테마 적용 (specs/shop.md "섬 테마 적용"). */
@Service
@RequiredArgsConstructor
public class IslandThemeService {

    private final InviteRules rules;
    private final ShopFacade shopFacade;
    private final ApplicationEventPublisher events;

    /**
     * 섬장이 가진 테마를 내 섬에 적용한다. 섬장이 아니거나 없는 섬이면 403 NOT_ISLAND_OWNER, 갖지 않은 테마면 404 NOT_FOUND. 이미 그
     * 테마면 아무것도 하지 않는다.
     */
    @Transactional
    public void apply(Long islandId, Long themeItemId, Long userId) {
        Island island = rules.lockOwnedIsland(islandId, userId);
        if (!shopFacade.ownsTheme(userId, themeItemId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
        }
        if (Objects.equals(island.getThemeItemId(), themeItemId)) {
            return;
        }
        island.applyTheme(themeItemId);
        events.publishEvent(new IslandThemeChangedEvent(islandId, themeItemId, shopFacade.themeName(themeItemId)));
    }
}

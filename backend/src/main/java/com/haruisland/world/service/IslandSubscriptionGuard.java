package com.haruisland.world.service;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.websocket.StompSubscriptionGuard;
import com.haruisland.island.IslandFacade;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 섬 채널({@code /topic/island/{islandId}/...})은 그 섬 멤버만 구독할 수 있다 (specs/security.md의 섬 채널 구독·전송).
 *
 * <p>멤버가 아니거나 없는 섬이면 {@code NOT_ISLAND_MEMBER}로 거부되고 연결이 닫힌다. 정상 프론트는 자기 섬만 구독하므로 이 경우가 생기지
 * 않는다 (specs/errors.md). 구독은 섬에 들어갈 때 몇 번뿐이라 매번 DB로 확인한다.
 */
@Component
@RequiredArgsConstructor
public class IslandSubscriptionGuard implements StompSubscriptionGuard {

    /** 섬 번호가 long 범위를 넘으면 숫자로 읽지 못하므로 18자리까지만 섬 채널로 본다. 그보다 긴 번호의 섬은 없다. */
    private static final Pattern ISLAND_TOPIC = Pattern.compile("^/topic/island/(\\d{1,18})(/.*)?$");

    /** 섬 채널처럼 보이지만 번호를 읽지 못하는 주소. 구독해도 아무도 발행하지 않지만, 섬 채널 규칙을 피하는 길이 되지 않게 막는다. */
    private static final String ISLAND_TOPIC_PREFIX = "/topic/island/";

    private final IslandFacade islandFacade;

    @Override
    public void check(AuthUser user, String destination) {
        Long islandId = islandIdOf(destination);
        if (islandId != null) {
            islandFacade.requireMember(islandId, user.userId());
        }
    }

    /** 섬 채널이면 섬 번호, 아니면 null ({@link IslandSubscribeRecheck}도 쓴다). 번호를 읽지 못하는 섬 채널 주소는 없는 섬(-1)과 같게 본다. */
    static Long islandIdOf(String destination) {
        if (destination == null || !destination.startsWith(ISLAND_TOPIC_PREFIX)) {
            return null;
        }
        Matcher matcher = ISLAND_TOPIC.matcher(destination);
        return matcher.matches() ? Long.valueOf(matcher.group(1)) : -1L;
    }
}

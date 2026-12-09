package com.haruisland.world.dto;

import java.time.Instant;
import java.util.List;

/**
 * 섬에 들어온 사람에게 {@code /user/queue/island/snapshot}으로 한 번 보내는 그 섬의 현재 상태 (specs/island.md의 섬 입장).
 *
 * @param islandId 들어온 섬
 * @param users 지금 그 섬에 있는 사람 모두 (들어온 사람 자신 포함). 마지막 위치와 아바타 캐릭터·펫
 * @param theme 섬 테마 이름 (상점 테마 코드, 예: sunset. {@code ShopFacade.themeName}으로 꺼냄). null이면 기본 테마. 입장할 때
 *     채우는 일은 실시간 기능이 THEME 발행과 함께 붙이며, 그 전까지는 null
 * @param serverTime 서버 시각. 섬지기 위치 계산에 쓴다 (specs/ai.md)
 */
public record IslandSnapshot(Long islandId, List<PresentUser> users, String theme, Instant serverTime) {}

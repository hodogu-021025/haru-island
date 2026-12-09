package com.haruisland.island.dto;

import java.util.List;

/**
 * 섬 정보와 멤버 목록. 멤버는 섬장이 먼저, 그다음 들어온 순서.
 *
 * @param themeItemId 적용한 섬 테마 아이템. null이면 기본 테마
 */
public record IslandDetailResponse(Long islandId, String name, Long themeItemId, List<IslandMemberResponse> members) {}

package com.haruisland.island.dto;

import java.util.List;

/**
 * 섬 정보와 멤버 목록. 멤버는 섬장이 먼저, 그다음 들어온 순서.
 *
 * @param themeItemId 적용한 섬 테마 아이템. null이면 기본 테마. 섬 설정 화면이 적용 중인 아이템을 표시할 때 쓴다
 * @param theme 적용한 섬 테마의 이름 (예: sunset). null이면 기본 테마. 3D 화면이 이 이름으로 색 묶음을 고른다
 */
public record IslandDetailResponse(
        Long islandId, String name, Long themeItemId, String theme, List<IslandMemberResponse> members) {}

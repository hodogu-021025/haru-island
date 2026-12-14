package com.haruisland.island;

/**
 * 회원이 섬장인 내 섬의 요약 ({@link IslandFacade#findOwnedIsland}).
 *
 * @param name 섬 이름
 * @param memberCount 섬장을 뺀 섬원 수. 혼자면 0
 */
public record OwnedIsland(String name, long memberCount) {}

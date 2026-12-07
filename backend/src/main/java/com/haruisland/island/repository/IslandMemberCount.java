package com.haruisland.island.repository;

/** 섬 하나의 인원 (섬장 포함). 여러 섬의 인원을 한 번에 셀 때 쓴다. */
public record IslandMemberCount(Long islandId, Long count) {}

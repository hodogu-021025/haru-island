package com.haruisland.island.dto;

/** 섬 테마 적용. {@code itemId}가 null이면 기본 테마로 되돌린다. */
public record ThemeRequest(Long itemId) {}

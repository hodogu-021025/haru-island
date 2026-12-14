package com.haruisland.island.dto;

import java.util.List;

/** 목록은 배열을 그대로 주지 않고 items로 감싼다. 내 섬(OWNER)이 먼저, 초대받은 섬(MEMBER)이 다음이다. */
public record MyIslandListResponse(List<MyIslandResponse> items) {}

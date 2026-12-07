package com.haruisland.shop.dto;

import java.util.List;

/** 내 아이템 목록. 최근에 산 것부터. */
public record OwnedItemListResponse(List<OwnedItemResponse> items) {}

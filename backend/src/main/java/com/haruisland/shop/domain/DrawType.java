package com.haruisland.shop.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 뽑을 수 있는 것. 한 번에 한 종류에서만 뽑는다. */
@Getter
@RequiredArgsConstructor
public enum DrawType {
    CHARACTER(ItemType.CHARACTER),
    PET(ItemType.PET);

    private final ItemType itemType;
}

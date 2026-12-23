package com.haruisland.shop.domain;

/** 아이템 종류. */
public enum ItemType {
    /** 섬 테마 (하늘·바다·조명 색 묶음). 섬장이 내 섬에 적용한다. */
    THEME,
    /** 아바타 꾸미기 (모자, 옷 색 등). */
    AVATAR,
    /** 섬 꾸미기 (소품). 섬장이 내 섬에 놓는다. */
    ISLAND,
    /** 3D 섬의 내 아바타 캐릭터. 뽑아서만 얻는다. */
    CHARACTER,
    /** 아바타를 따라다니는 펫. 뽑아서만 얻는다. */
    PET
}

package com.haruisland.island.domain;

/** 닉네임 초대 상태. 대기 중(PENDING)이어도 만료 시각이 지났으면 만료로 본다. */
public enum InviteStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    CANCELED,
    EXPIRED
}

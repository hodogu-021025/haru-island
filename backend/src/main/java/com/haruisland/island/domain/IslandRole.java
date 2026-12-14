package com.haruisland.island.domain;

/** 섬 안에서의 역할. 한 사람은 OWNER 1개(내 섬), MEMBER 1개(초대받은 섬)까지 가진다. */
public enum IslandRole {
    OWNER,
    MEMBER
}

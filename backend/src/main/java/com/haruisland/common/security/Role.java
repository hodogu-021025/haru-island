package com.haruisland.common.security;

/** 회원 권한 (users.role). */
public enum Role {
    USER,
    ADMIN;

    /** Spring Security가 쓰는 권한 이름. hasRole("ADMIN")은 ROLE_ADMIN을 찾는다. */
    public String authority() {
        return "ROLE_" + name();
    }
}

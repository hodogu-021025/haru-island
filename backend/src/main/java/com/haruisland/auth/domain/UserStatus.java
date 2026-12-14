package com.haruisland.auth.domain;

/** 회원 상태 (users.status). */
public enum UserStatus {
    ACTIVE,
    /** 관리자가 정지함. 정지 기한(suspendedUntil)이 비어 있으면 기한 없는 정지. */
    SUSPENDED,
    /** 탈퇴함. 행은 지우지 않고 이메일·비밀번호·닉네임을 비운다. */
    WITHDRAWN
}

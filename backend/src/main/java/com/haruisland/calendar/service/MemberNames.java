package com.haruisland.calendar.service;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.domain.UserStatus;
import java.util.Set;

/** 일정·여행에 남은 회원 이름. 탈퇴했으면 "탈퇴한 사용자", 섬을 나갔으면 "나간 섬원" (specs/calendar.md "일정 권한"). */
final class MemberNames {

    private MemberNames() {}

    static String of(User user, Set<Long> memberIds) {
        if (user.getStatus() != UserStatus.WITHDRAWN && !memberIds.contains(user.getId())) {
            return ScheduleService.LEFT_MEMBER_NAME;
        }
        return user.displayName();
    }
}

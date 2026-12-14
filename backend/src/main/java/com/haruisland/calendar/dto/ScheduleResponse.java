package com.haruisland.calendar.dto;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 일정 하나.
 *
 * @param authorName 작성자 이름. 섬을 나갔으면 "나간 섬원", 탈퇴했으면 "탈퇴한 사용자"
 * @param editable 요청한 사람이 고칠 수 있는지 (작성자만). 프론트는 false면 수정 버튼을 숨긴다
 * @param deletable 요청한 사람이 지울 수 있는지 (작성자 + 섬장). 프론트는 false면 삭제 버튼을 숨긴다
 */
public record ScheduleResponse(
        Long id,
        String title,
        boolean allDay,
        Instant startAt,
        Instant endAt,
        LocalDate startDate,
        LocalDate endDate,
        Long authorId,
        String authorName,
        boolean editable,
        boolean deletable) {}

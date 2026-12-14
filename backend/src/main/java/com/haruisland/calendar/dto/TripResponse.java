package com.haruisland.calendar.dto;

import java.time.LocalDate;

/**
 * 여행 하나 (장소 제외). 목록·캘린더 띠, 만들기·고치기 응답에 쓴다.
 *
 * @param endDate 포함하지 않는 끝 날짜
 * @param dayCount 여행 일수 (1박 2일이면 2)
 * @param authorName 만든 사람. 섬을 나갔으면 "나간 섬원", 탈퇴했으면 "탈퇴한 사용자"
 * @param editable 요청한 사람이 제목·기간을 고칠 수 있는지 (만든 사람 + 섬장)
 * @param deletable 요청한 사람이 여행을 지울 수 있는지 (만든 사람 + 섬장)
 */
public record TripResponse(
        Long id,
        String title,
        LocalDate startDate,
        LocalDate endDate,
        int dayCount,
        Long authorId,
        String authorName,
        boolean editable,
        boolean deletable) {}

package com.haruisland.calendar.dto;

/**
 * 여행의 장소 하나. 장소 편집은 섬원 모두가 하므로 권한 값이 없다.
 *
 * @param position 그 날 안의 순서 (0부터)
 * @param addedByName 담은 사람. 섬을 나갔으면 "나간 섬원", 탈퇴했으면 "탈퇴한 사용자"
 */
public record TripPlaceResponse(
        Long id,
        int dayNumber,
        int position,
        String kakaoPlaceId,
        String name,
        String address,
        double latitude,
        double longitude,
        String memo,
        Long addedById,
        String addedByName) {}

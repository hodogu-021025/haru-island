package com.haruisland.calendar.dto;

import com.haruisland.calendar.domain.TripPlace;
import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 장소 추가. 카카오 장소 검색 결과에서 고른 값을 브라우저가 보낸다 ({@code id}, {@code place_name}, 도로명 또는 지번 주소, {@code y}·{@code x}).
 * 그 날({@code dayNumber})의 맨 뒤에 담긴다.
 */
public record TripPlaceRequest(
        @NotNull(message = "몇째 날인지 골라 주세요") @Min(value = 1, message = "몇째 날은 1부터입니다")
        Integer dayNumber,

        @NotBlank(message = "장소 번호가 없습니다") @Pattern(regexp = "[0-9]{1,20}", message = "장소 번호 형식이 올바르지 않습니다")
        String kakaoPlaceId,

        @NotBlankText(message = "장소 이름이 없습니다")
        @TrimmedLength(max = TripPlace.NAME_MAX_LENGTH, message = "장소 이름은 100자 이하여야 합니다")
        String name,

        @TrimmedLength(max = TripPlace.ADDRESS_MAX_LENGTH, message = "주소는 200자 이하여야 합니다")
        String address,

        @NotNull(message = "위도가 없습니다")
        @DecimalMin(value = "-90", message = "위도가 올바르지 않습니다")
        @DecimalMax(value = "90", message = "위도가 올바르지 않습니다")
        Double latitude,

        @NotNull(message = "경도가 없습니다")
        @DecimalMin(value = "-180", message = "경도가 올바르지 않습니다")
        @DecimalMax(value = "180", message = "경도가 올바르지 않습니다")
        Double longitude,

        @TrimmedLength(max = TripPlace.MEMO_MAX_LENGTH, message = "메모는 100자 이하여야 합니다")
        String memo) {}

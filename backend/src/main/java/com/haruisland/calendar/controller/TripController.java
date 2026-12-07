package com.haruisland.calendar.controller;

import com.haruisland.calendar.dto.TripDayOrderRequest;
import com.haruisland.calendar.dto.TripDetailResponse;
import com.haruisland.calendar.dto.TripListResponse;
import com.haruisland.calendar.dto.TripPlaceRequest;
import com.haruisland.calendar.dto.TripPlaceResponse;
import com.haruisland.calendar.dto.TripPlaceUpdateRequest;
import com.haruisland.calendar.dto.TripRequest;
import com.haruisland.calendar.dto.TripResponse;
import com.haruisland.calendar.service.TripPlaceService;
import com.haruisland.calendar.service.TripService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 섬의 여행 계획 (specs/trip.md). 모두 섬 멤버만 부를 수 있다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/islands/{islandId}/trips")
public class TripController {

    private final TripService tripService;
    private final TripPlaceService tripPlaceService;

    /** 기간과 겹치는 여행 (캘린더 띠). {@code from}·{@code to}는 날짜이고 {@code to}는 포함하지 않는다 (최대 62일). */
    @GetMapping
    TripListResponse list(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return tripService.list(islandId, user.userId(), from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TripResponse create(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TripRequest request) {
        return tripService.create(islandId, user.userId(), request);
    }

    @GetMapping("/{tripId}")
    TripDetailResponse get(
            @PathVariable Long islandId, @PathVariable Long tripId, @AuthenticationPrincipal AuthUser user) {
        return tripService.get(islandId, tripId, user.userId());
    }

    @PatchMapping("/{tripId}")
    TripResponse update(
            @PathVariable Long islandId,
            @PathVariable Long tripId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TripRequest request) {
        return tripService.update(islandId, tripId, user.userId(), request);
    }

    @DeleteMapping("/{tripId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long islandId, @PathVariable Long tripId, @AuthenticationPrincipal AuthUser user) {
        tripService.delete(islandId, tripId, user.userId());
    }

    @PostMapping("/{tripId}/places")
    @ResponseStatus(HttpStatus.CREATED)
    TripPlaceResponse addPlace(
            @PathVariable Long islandId,
            @PathVariable Long tripId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TripPlaceRequest request) {
        return tripPlaceService.add(islandId, tripId, user.userId(), request);
    }

    @PatchMapping("/{tripId}/places/{placeId}")
    TripPlaceResponse updatePlace(
            @PathVariable Long islandId,
            @PathVariable Long tripId,
            @PathVariable Long placeId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TripPlaceUpdateRequest request) {
        return tripPlaceService.update(islandId, tripId, placeId, user.userId(), request);
    }

    @DeleteMapping("/{tripId}/places/{placeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deletePlace(
            @PathVariable Long islandId,
            @PathVariable Long tripId,
            @PathVariable Long placeId,
            @AuthenticationPrincipal AuthUser user) {
        tripPlaceService.delete(islandId, tripId, placeId, user.userId());
    }

    /** 그 날의 순서 바꾸기. 그 날의 장소 id를 바꾼 순서대로 전부 보낸다. */
    @PutMapping("/{tripId}/days/{dayNumber}/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reorder(
            @PathVariable Long islandId,
            @PathVariable Long tripId,
            @PathVariable int dayNumber,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TripDayOrderRequest request) {
        tripPlaceService.reorder(islandId, tripId, dayNumber, user.userId(), request);
    }
}

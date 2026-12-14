package com.haruisland.calendar.controller;

import com.haruisland.calendar.dto.ScheduleListResponse;
import com.haruisland.calendar.dto.ScheduleRequest;
import com.haruisland.calendar.dto.ScheduleResponse;
import com.haruisland.calendar.service.ScheduleService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/islands/{islandId}/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;

    /** 기간과 겹치는 일정. {@code from}·{@code to}는 날짜이고 {@code to}는 포함하지 않는다 (최대 62일). */
    @GetMapping
    ScheduleListResponse list(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return scheduleService.list(islandId, user.userId(), from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ScheduleResponse create(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody ScheduleRequest request) {
        return scheduleService.create(islandId, user.userId(), request);
    }

    @PatchMapping("/{scheduleId}")
    ScheduleResponse update(
            @PathVariable Long islandId,
            @PathVariable Long scheduleId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody ScheduleRequest request) {
        return scheduleService.update(islandId, scheduleId, user.userId(), request);
    }

    @DeleteMapping("/{scheduleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long islandId, @PathVariable Long scheduleId, @AuthenticationPrincipal AuthUser user) {
        scheduleService.delete(islandId, scheduleId, user.userId());
    }
}

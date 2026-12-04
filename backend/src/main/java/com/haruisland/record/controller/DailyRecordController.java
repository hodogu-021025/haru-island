package com.haruisland.record.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.record.dto.DailyRecordListResponse;
import com.haruisland.record.dto.DailyRecordRequest;
import com.haruisland.record.dto.DailyRecordResponse;
import com.haruisland.record.service.DailyRecordService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 내 하루 기록. 경로에 회원 번호가 없고 토큰의 회원으로만 조회한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/me/daily-records")
public class DailyRecordController {

    private final DailyRecordService dailyRecordService;

    /** 기간 안의 내 기록. {@code from}·{@code to}는 날짜이고 {@code to}는 포함하지 않는다 (최대 62일). */
    @GetMapping
    DailyRecordListResponse list(
            @AuthenticationPrincipal AuthUser user,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return dailyRecordService.list(user.userId(), from, to);
    }

    @PutMapping("/{date}")
    DailyRecordResponse write(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody DailyRecordRequest request) {
        return dailyRecordService.write(user.userId(), date, request);
    }

    @DeleteMapping("/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        dailyRecordService.delete(user.userId(), date);
    }
}

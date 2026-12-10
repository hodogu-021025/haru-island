package com.haruisland.chat.controller;

import com.haruisland.chat.dto.ReportCreateRequest;
import com.haruisland.chat.dto.ReportResponse;
import com.haruisland.chat.service.ReportService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 사용자 쪽 신고. 넣기만 하고 고치거나 지울 수 없다 (specs/admin.md "신고"). 처리는 관리자 쪽 주소다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ReportResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ReportCreateRequest request) {
        return reportService.create(user.userId(), request);
    }
}

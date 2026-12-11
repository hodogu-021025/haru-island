package com.haruisland.chat.controller;

import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.dto.AdminReportListResponse;
import com.haruisland.chat.service.AdminReportService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 신고 처리. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/reports")
public class AdminReportController {

    private final AdminReportService adminReportService;

    /** 신고 목록, 최근 것부터. {@code status}를 비우면 모든 상태. 미처리부터 보려면 {@code status=OPEN}으로 부른다. */
    @GetMapping
    AdminReportListResponse list(
            @RequestParam(required = false) ReportStatus status,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return adminReportService.list(status, before, size);
    }
}

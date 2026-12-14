package com.haruisland.chat.controller;

import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.dto.AdminReportListResponse;
import com.haruisland.chat.dto.ReportResolveRequest;
import com.haruisland.chat.dto.ReportResolveResponse;
import com.haruisland.chat.service.AdminReportService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 신고 처리. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 처리는 조치 이력에 남는다. */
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

    /** 신고를 기각·경고·정지로 처리한다. 경고가 설정값에 닿으면 자동 정지까지 가고, 응답의 {@code autoSuspended}가 알려 준다. */
    @PostMapping("/{id}/resolve")
    ReportResolveResponse resolve(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long id,
            @Valid @RequestBody ReportResolveRequest request) {
        return adminReportService.resolve(admin.userId(), id, request);
    }
}

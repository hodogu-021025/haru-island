package com.haruisland.admin.controller;

import com.haruisland.admin.dto.AdminStatsResponse;
import com.haruisland.admin.service.AdminStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 대시보드 숫자. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/stats")
public class AdminStatsController {

    private final AdminStatsService statsService;

    @GetMapping
    AdminStatsResponse stats() {
        return statsService.stats();
    }
}

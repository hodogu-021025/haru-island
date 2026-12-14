package com.haruisland.ai.controller;

import com.haruisland.ai.dto.AiFailureListResponse;
import com.haruisland.ai.dto.AiUsageResponse;
import com.haruisland.ai.service.AiUsageService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 화면의 AI 사용량. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/ai-usage")
public class AdminAiUsageController {

    private final AiUsageService aiUsageService;

    /** 최근 {@code days}일(오늘 포함, 1~30)의 날짜별·결과별 호출 수와 오늘의 무료 한도 대비 사용률. */
    @GetMapping
    AiUsageResponse usage(@RequestParam(defaultValue = "7") @Min(1) @Max(30) int days) {
        return aiUsageService.usage(days);
    }

    /** 실패 기록, 최근 것부터. 다음 쪽은 받은 마지막 id를 {@code before}로 넘긴다. */
    @GetMapping("/failures")
    AiFailureListResponse failures(
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return aiUsageService.failures(before, size);
    }
}

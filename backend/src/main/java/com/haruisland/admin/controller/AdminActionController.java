package com.haruisland.admin.controller;

import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.dto.AdminActionListResponse;
import com.haruisland.admin.service.AdminActionService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 조치 이력. 수정·삭제 API는 없다. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/actions")
public class AdminActionController {

    private final AdminActionService actionService;

    /**
     * 조치 이력, 최근 것부터. 다음 쪽은 받은 마지막 id를 {@code before}로 넘긴다.
     *
     * @param from 이 날짜부터 (한국 날짜, 포함)
     * @param to 이 날짜 전까지 (포함하지 않음)
     * @param targetUserId 이 회원이 대상인 조치만
     */
    @GetMapping
    AdminActionListResponse list(
            @RequestParam(required = false) Long adminId,
            @RequestParam(required = false) AdminActionType type,
            @RequestParam(required = false) Long targetUserId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return actionService.list(adminId, type, targetUserId, from, to, before, size);
    }
}

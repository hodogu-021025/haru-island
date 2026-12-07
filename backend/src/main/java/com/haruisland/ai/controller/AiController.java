package com.haruisland.ai.controller;

import com.haruisland.ai.dto.ScheduleDraftRequest;
import com.haruisland.ai.dto.ScheduleDraftResponse;
import com.haruisland.ai.dto.ScheduleQueryRequest;
import com.haruisland.ai.dto.ScheduleQueryResponse;
import com.haruisland.ai.service.ScheduleDraftService;
import com.haruisland.ai.service.ScheduleQueryService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/islands/{islandId}/ai")
public class AiController {

    private final ScheduleDraftService scheduleDraftService;
    private final ScheduleQueryService scheduleQueryService;

    /** 말한 문장으로 일정 초안을 만든다. 초안은 저장하지 않으므로 200이다. */
    @PostMapping("/schedule-draft")
    ScheduleDraftResponse scheduleDraft(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody ScheduleDraftRequest request) {
        return scheduleDraftService.createDraft(islandId, user.userId(), request.text());
    }

    /** 일정에 대한 질문에 답한다. 읽기만 하므로 200이다. */
    @PostMapping("/schedule-query")
    ScheduleQueryResponse scheduleQuery(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody ScheduleQueryRequest request) {
        return scheduleQueryService.query(islandId, user.userId(), request.text());
    }
}

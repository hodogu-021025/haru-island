package com.haruisland.ai.service;

import com.haruisland.ai.domain.AiCallKind;
import com.haruisland.ai.dto.ScheduleDraftResponse;
import com.haruisland.common.time.AppTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 말한 문장으로 일정 초안을 만든다 (specs/ai.md 4번). 초안은 저장하지 않고, 사용자가 확인한 뒤 일반 일정 생성 API로 등록한다.
 *
 * <p>멤버 확인, 호출 제한, 하루 한도, 기록은 {@link AiCallGuard}가 한다.
 */
@Service
@RequiredArgsConstructor
public class ScheduleDraftService {

    private final AiCallGuard guard;
    private final ScheduleDraftLlm llm;
    private final ScheduleDraftParser parser;
    private final AppTime appTime;

    public ScheduleDraftResponse createDraft(Long islandId, Long userId, String text) {
        return guard.run(islandId, userId, AiCallKind.DRAFT, () -> {
            LlmScheduleDraft llmDraft = llm.draft(text, appTime.now());
            return parser.parse(llmDraft, text, appTime.today());
        });
    }
}

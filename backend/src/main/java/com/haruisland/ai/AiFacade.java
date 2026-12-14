package com.haruisland.ai;

import com.haruisland.ai.service.AiUsageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능(관리자 대시보드)이 AI 기능을 쓸 때 거치는 공개 클래스. */
@Component
@RequiredArgsConstructor
public class AiFacade {

    private final AiUsageService aiUsageService;

    /** 오늘(한국 날짜) AI 호출 수와 무료 하루 한도 대비 사용률. */
    public AiTodayUsage todayUsage() {
        return aiUsageService.todayUsage();
    }
}

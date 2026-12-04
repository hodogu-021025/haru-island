package com.haruisland.ai.service;

import com.haruisland.ai.domain.AiCall;
import com.haruisland.ai.repository.AiCallRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** AI 호출 기록을 남긴다. LLM 호출이 트랜잭션 밖에서 끝난 뒤 짧은 트랜잭션으로 한 줄만 저장한다. */
@Service
@RequiredArgsConstructor
public class AiCallRecorder {

    private final AiCallRepository aiCallRepository;

    @Transactional
    public void record(AiCall call) {
        aiCallRepository.save(call);
    }
}

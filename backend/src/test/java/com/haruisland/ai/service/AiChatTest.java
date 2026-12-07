package com.haruisland.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.ai.domain.AiFailure;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiChatTest {

    @Test
    @DisplayName("제공자 오류는 예외 사슬에서 HTTP 상태를 찾고, 맨 안쪽 예외의 종류와 메시지를 남긴다")
    void providerFailure() {
        RuntimeException root = new IllegalStateException("503 Service Unavailable. This model is overloaded");
        RuntimeException wrapped = new RuntimeException("Failed to generate content", root);

        AiFailure failure = AiChat.providerFailure(wrapped);

        assertThat(failure.status()).isEqualTo(503);
        assertThat(failure.type()).isEqualTo("IllegalStateException");
        assertThat(failure.message()).startsWith("503 Service Unavailable");
    }

    @Test
    @DisplayName("메시지에 상태가 없으면 상태는 비워 둔다")
    void providerFailureWithoutStatus() {
        AiFailure failure = AiChat.providerFailure(new RuntimeException("connection reset"));

        assertThat(failure.status()).isNull();
        assertThat(failure.type()).isEqualTo("RuntimeException");
    }
}

package com.haruisland.chat.service;

import com.haruisland.chat.config.ChatProperties;
import com.haruisland.chat.repository.ChatMessageRepository;
import com.haruisland.common.time.AppTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 오래된 전체 채팅 메시지 지우기 (specs/chat.md "6개월이 지난 메시지는 지웁니다"). 매일 부르는 일은 {@link ChatMessageCleanupJob}이 한다.
 *
 * <p>한국 날짜로 오늘에서 {@code retentionMonths}달 전 0시보다 먼저 보낸 메시지를 지운다. 6이면 오늘이 2026-12-16일 때 06-16 0시 전
 * 메시지가 지워진다. 처리하지 않은 신고가 걸린 메시지는 남겼다가, 신고를 처리한 뒤의 정리에서 지운다 (메시지가 있어야 쓴 사람을 찾아
 * 경고·정지할 수 있다. {@link AdminReportService}).
 */
@Component
@RequiredArgsConstructor
public class ChatMessageCleanup {

    private final ChatMessageRepository chatMessageRepository;
    private final ChatProperties properties;
    private final AppTime appTime;

    /**
     * 남기는 기간보다 오래된 메시지를 지우고 지운 행 수를 돌려준다.
     *
     * <p>삭제 쿼리는 트랜잭션이 있어야 해서, 반드시 다른 빈에서 불러 프록시를 거치게 한다 (같은 클래스 안에서 부르면 {@code @Transactional}이 걸리지
     * 않는다).
     */
    @Transactional
    public int deleteExpired() {
        var cutoff = appTime.startOfDay(appTime.today().minusMonths(properties.retentionMonths()));
        return chatMessageRepository.deleteSentBefore(cutoff);
    }
}

package com.haruisland.chat.repository;

import com.haruisland.chat.domain.ChatMessage;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /** 섬의 최근 메시지. 처음 들어올 때. */
    @EntityGraph(attributePaths = "sender")
    List<ChatMessage> findByIslandIdOrderByIdDesc(Long islandId, Limit limit);

    /** before보다 앞의 메시지. 위로 스크롤할 때. */
    @EntityGraph(attributePaths = "sender")
    List<ChatMessage> findByIslandIdAndIdLessThanOrderByIdDesc(Long islandId, Long before, Limit limit);
}

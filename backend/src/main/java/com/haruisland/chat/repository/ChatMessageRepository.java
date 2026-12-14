package com.haruisland.chat.repository;

import com.haruisland.chat.domain.ChatMessage;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /** 섬의 최근 메시지. 처음 들어올 때. */
    @EntityGraph(attributePaths = "sender")
    List<ChatMessage> findByIslandIdOrderByIdDesc(Long islandId, Limit limit);

    /** before보다 앞의 메시지. 위로 스크롤할 때. */
    @EntityGraph(attributePaths = "sender")
    List<ChatMessage> findByIslandIdAndIdLessThanOrderByIdDesc(Long islandId, Long before, Limit limit);

    /**
     * 메시지 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 관리자 둘이 같은 메시지를 동시에 가리면 뒤의 요청이 기다렸다가 이미 가려진 행을 읽는다.
     * 잠그지 않으면 둘 다 "아직 안 가려짐"으로 읽어 조치 이력이 두 줄 남고 화면에도 두 번 알린다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM ChatMessage m WHERE m.id = :id")
    Optional<ChatMessage> findByIdForUpdate(@Param("id") Long id);
}

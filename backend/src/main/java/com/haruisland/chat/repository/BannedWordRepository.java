package com.haruisland.chat.repository;

import com.haruisland.chat.domain.BannedWord;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BannedWordRepository extends JpaRepository<BannedWord, Long> {

    /** 전부, 단어 순으로. 메모리에 올릴 때와 관리자 목록에 쓴다. */
    List<BannedWord> findAllByOrderByWordAsc();

    /** 이미 등록된 말인지. {@link BannedWord#normalize}를 거친 값으로 묻는다. */
    boolean existsByWord(String word);

    /**
     * 지우기 전에 행을 잠그고 읽는다 (SELECT ... FOR UPDATE).
     *
     * <p>두 관리자가 동시에 같은 금칙어를 지우면, 뒤의 요청은 앞의 것이 끝날 때까지 여기서 기다렸다가 "없음"을 본다. 잠그지 않으면 둘 다 행을 찾은
     * 뒤 뒤의 삭제가 지울 행이 없어 예외가 나고 500이 된다 ({@code ChatMessageRepository.findByIdForUpdate}와 같은 방식).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM BannedWord b WHERE b.id = :id")
    Optional<BannedWord> findByIdForUpdate(@Param("id") Long id);
}

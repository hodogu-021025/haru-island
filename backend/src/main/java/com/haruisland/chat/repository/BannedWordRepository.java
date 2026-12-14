package com.haruisland.chat.repository;

import com.haruisland.chat.domain.BannedWord;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BannedWordRepository extends JpaRepository<BannedWord, Long> {

    /** 전부, 단어 순으로. 메모리에 올릴 때와 관리자 목록에 쓴다. */
    List<BannedWord> findAllByOrderByWordAsc();

    /** 이미 등록된 말인지. {@link BannedWord#normalize}를 거친 값으로 묻는다. */
    boolean existsByWord(String word);
}

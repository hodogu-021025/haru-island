package com.haruisland.admin.repository;

import com.haruisland.admin.domain.Notice;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 공지. "보이는 공지"는 지운 표시가 없는 공지다. */
public interface NoticeRepository extends JpaRepository<Notice, Long> {

    /** 보이는 공지 한 건. */
    Optional<Notice> findByIdAndDeletedAtIsNull(Long id);

    /**
     * 공지 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 고치기와 지우기가 겹치면 뒤의 요청이 기다렸다가 바뀐 행을 읽는다. 잠그지 않으면 고치기가
     * 읽어 둔 옛 값으로 저장하면서 방금 지운 공지를 되살릴 수 있다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT n FROM Notice n WHERE n.id = :id")
    Optional<Notice> findByIdForUpdate(@Param("id") Long id);

    /** 보이는 고정 공지 전부, 최근 것부터. */
    List<Notice> findByPinnedTrueAndDeletedAtIsNullOrderByIdDesc();

    /** 보이는 고정 안 된 공지, 최근 것부터. */
    List<Notice> findByPinnedFalseAndDeletedAtIsNullOrderByIdDesc(Limit limit);

    /** 보이는 고정 안 된 공지 중 {@code beforeId}보다 오래된 것, 최근 것부터 (다음 쪽). */
    List<Notice> findByPinnedFalseAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(Long beforeId, Limit limit);

    /** 고정된 공지 수. 지운 공지는 고정이 풀려 있어(DB 제약) 결과는 같지만, 조건을 넣어야 보이는 공지 부분 인덱스(idx_notices_visible)를 탄다. */
    long countByPinnedTrueAndDeletedAtIsNull();

    /**
     * 공지 고정을 트랜잭션이 끝날 때까지 한 줄로 세운다 (PostgreSQL advisory lock, 커밋·롤백 때 풀림).
     *
     * <p>고정 공지 수를 센 뒤 고정하므로, 잠그지 않으면 두 관리자가 동시에 고정할 때 둘 다 같은 수를 보고 한도를 넘는다. 첫 번째 값은 공지 고정을
     * 뜻하는 고정 번호로, 문의 쓰기(InquiryRepository#lockWritesOf)와 겹치지 않게 한다.
     */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(:namespace, 0) AS text)", nativeQuery = true)
    String lockPinChanges(@Param("namespace") int namespace);
}

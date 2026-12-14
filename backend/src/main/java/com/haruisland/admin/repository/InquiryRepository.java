package com.haruisland.admin.repository;

import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InquiryRepository extends JpaRepository<Inquiry, Long> {

    /** 내 문의 한 건. 남의 문의는 없는 것으로 본다. */
    Optional<Inquiry> findByIdAndUserId(Long id, Long userId);

    Optional<Inquiry> findByUserIdAndRequestId(Long userId, UUID requestId);

    /** 내 문의, 최근 것부터. */
    List<Inquiry> findByUserIdOrderByIdDesc(Long userId, Limit limit);

    /** 내 문의 중 {@code beforeId}보다 오래된 것, 최근 것부터 (다음 쪽). */
    List<Inquiry> findByUserIdAndIdLessThanOrderByIdDesc(Long userId, Long beforeId, Limit limit);

    long countByUserIdAndStatus(Long userId, InquiryStatus status);

    long countByStatus(InquiryStatus status);

    /**
     * 이 회원의 문의 쓰기를 트랜잭션이 끝날 때까지 한 줄로 세운다 (PostgreSQL advisory lock, 커밋·롤백 때 풀림).
     *
     * <p>답변을 기다리는 문의 수를 센 뒤 저장하므로, 잠그지 않으면 동시에 온 두 요청이 같은 수를 보고 둘 다 저장해 한도를 넘는다. 문의 행은 아직
     * 없어서 행 잠금을 쓸 수 없다. 첫 번째 값은 문의 쓰기를 뜻하는 고정 번호로, 다른 기능이 advisory lock을 쓸 때 겹치지 않게 한다.
     */
    @Query(
            value = "SELECT CAST(pg_advisory_xact_lock(:namespace, CAST(:userId % 2147483647 AS integer)) AS text)",
            nativeQuery = true)
    String lockWritesOf(@Param("namespace") int namespace, @Param("userId") long userId);

    /** 모든 문의, 최근 것부터 (관리자 목록). */
    List<Inquiry> findAllByOrderByIdDesc(Limit limit);

    /** {@code beforeId}보다 오래된 문의, 최근 것부터 (관리자 목록 다음 쪽). */
    List<Inquiry> findByIdLessThanOrderByIdDesc(Long beforeId, Limit limit);

    /** 그 상태의 문의, 최근 것부터. {@code (status, id)} 인덱스로 읽는다. */
    List<Inquiry> findByStatusOrderByIdDesc(InquiryStatus status, Limit limit);

    List<Inquiry> findByStatusAndIdLessThanOrderByIdDesc(InquiryStatus status, Long beforeId, Limit limit);

    /**
     * 문의 한 건을 행 잠금({@code FOR UPDATE})으로 읽는다. 답변·상태 바꾸기가 쓴다.
     *
     * <p>잠그지 않으면 두 관리자가 함께 처리할 때 둘 다 "답변 없음"을 보고 둘 다 저장하거나, 옛 값을 읽은 쪽이 행 전체를 덮어써 먼저 단 답변을
     * 지운다 (Hibernate는 바뀐 엔티티의 모든 칸을 저장한다).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Inquiry i WHERE i.id = :id")
    Optional<Inquiry> findByIdForUpdate(@Param("id") Long id);
}

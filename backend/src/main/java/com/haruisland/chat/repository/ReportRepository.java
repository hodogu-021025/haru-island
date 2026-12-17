package com.haruisland.chat.repository;

import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.domain.ReportTargetType;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReportRepository extends JpaRepository<Report, Long> {

    /**
     * 신고 행을 잠그고 읽는다. 관리자 처리는 이것으로 읽는다.
     *
     * <p>두 관리자가 같은 신고를 동시에 처리하면, 나중 요청은 앞 트랜잭션이 끝날 때까지 여기서 기다렸다가 이미 처리된 상태를
     * 읽는다. 잠그지 않으면 둘 다 OPEN을 보고 경고가 두 번 쌓인다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Report r where r.id = :id")
    Optional<Report> findByIdForUpdate(@Param("id") Long id);

    /** 같은 사람이 같은 대상을 이미 신고했는지 (409 ALREADY_REPORTED). */
    boolean existsByReporterIdAndTargetTypeAndTargetId(Long reporterId, ReportTargetType targetType, Long targetId);

    /** 상태별 신고 수. 대시보드의 미처리 신고 수(OPEN)에 쓴다. */
    long countByStatus(ReportStatus status);

    /** 관리자 목록 첫 쪽, 모든 상태. */
    List<Report> findAllByOrderByIdDesc(Limit limit);

    /** 관리자 목록 다음 쪽, 모든 상태. */
    List<Report> findByIdLessThanOrderByIdDesc(Long before, Limit limit);

    /** 관리자 목록 첫 쪽, 그 상태만 (idx_reports_status_id). */
    List<Report> findByStatusOrderByIdDesc(ReportStatus status, Limit limit);

    /** 관리자 목록 다음 쪽, 그 상태만. */
    List<Report> findByStatusAndIdLessThanOrderByIdDesc(ReportStatus status, Long before, Limit limit);
}

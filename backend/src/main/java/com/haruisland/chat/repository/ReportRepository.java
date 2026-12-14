package com.haruisland.chat.repository;

import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.domain.ReportTargetType;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {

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

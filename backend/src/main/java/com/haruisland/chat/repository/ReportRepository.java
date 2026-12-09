package com.haruisland.chat.repository;

import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.domain.ReportTargetType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {

    /** 같은 사람이 같은 대상을 이미 신고했는지 (409 ALREADY_REPORTED). */
    boolean existsByReporterIdAndTargetTypeAndTargetId(Long reporterId, ReportTargetType targetType, Long targetId);

    /** 상태별 신고 수. 대시보드의 미처리 신고 수(OPEN)에 쓴다. */
    long countByStatus(ReportStatus status);
}

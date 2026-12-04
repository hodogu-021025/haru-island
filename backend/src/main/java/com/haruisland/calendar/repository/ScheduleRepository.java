package com.haruisland.calendar.repository;

import com.haruisland.calendar.domain.Schedule;
import org.springframework.data.jpa.repository.JpaRepository;

/** 일정 조회. 기간 조회는 일정 API 작업에서 붙인다. */
public interface ScheduleRepository extends JpaRepository<Schedule, Long> {}

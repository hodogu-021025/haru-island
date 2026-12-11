package com.haruisland.chat.repository;

import com.haruisland.chat.domain.Warning;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WarningRepository extends JpaRepository<Warning, Long> {

    /** 그 회원이 받은 경고 수. 3회 자동 정지 판단과 회원 상세의 경고 수에 쓴다. */
    long countByUserId(Long userId);

    /** 아직 확인하지 않은 경고 (로그인 후 배너). 최근 것부터. */
    List<Warning> findByUserIdAndConfirmedAtIsNullOrderByIdDesc(Long userId);

    /** 내 경고 전부, 최근 것부터. 3회면 정지라 사람당 몇 건뿐이어서 페이징하지 않는다. */
    List<Warning> findByUserIdOrderByIdDesc(Long userId);
}

package com.haruisland.admin.repository;

import com.haruisland.auth.domain.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** 대시보드에 보여 줄 회원 수를 센다. 회원 행을 읽지 않고 개수만 센다. */
@Repository
@RequiredArgsConstructor
public class AdminStatsQuery {

    private final EntityManager entityManager;

    /** 탈퇴하지 않은 회원 수. */
    public long countMembers() {
        return entityManager
                .createQuery("select count(u) from User u where u.status <> :withdrawn", Long.class)
                .setParameter("withdrawn", UserStatus.WITHDRAWN)
                .getSingleResult();
    }

    /** {@code from} 이후에 가입했고 탈퇴하지 않은 회원 수. */
    public long countSignupsSince(Instant from) {
        return entityManager
                .createQuery(
                        "select count(u) from User u where u.createdAt >= :from and u.status <> :withdrawn", Long.class)
                .setParameter("from", from)
                .setParameter("withdrawn", UserStatus.WITHDRAWN)
                .getSingleResult();
    }
}

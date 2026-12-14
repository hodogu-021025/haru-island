package com.haruisland.admin.repository;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.domain.UserStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 관리자 화면이 회원을 <b>읽기만</b> 하는 조회. 다른 기능의 엔티티는 읽기용으로만 참조할 수 있어서(CONVENTIONS.md), 저장·수정 메서드가 없는
 * {@link Repository}로 둔다. 회원 상태를 바꾸는 일(정지·해제)은 로그인 기능의 AuthFacade로 한다.
 */
public interface AdminUserRepository extends Repository<User, Long> {

    Optional<User> findById(Long id);

    /**
     * 회원 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 관리자 정지·해제가 쓴다: 두 관리자가 같은 회원을 동시에 풀어도 뒤의 요청은 앞의 해제가
     * 커밋될 때까지 기다렸다가 풀린 상태를 읽으므로, 실제로 바뀐 한 번만 조치 이력에 남는다. 행을 바꾸는 일은 여전히 AuthFacade가 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    @Query("select u from User u where u.id in :ids")
    List<User> findAllByIdIn(@Param("ids") Collection<Long> ids);

    /**
     * 회원 검색, 최근 가입한 회원부터. 비어 있는 조건은 거르지 않는다.
     *
     * @param pattern 소문자로 바꾼 닉네임 LIKE 패턴 ({@code %} 포함, 특수 문자는 {@code \\}로 이스케이프). null이면 닉네임으로 거르지 않음
     * @param exactId 검색어가 숫자면 그 회원 번호도 찾는다. 닉네임 패턴과 OR로 묶인다
     * @param beforeId 이 id보다 작은 회원만 (더 보기)
     */
    @Query("""
            select u from User u
            where (:status is null or u.status = :status)
              and (:beforeId is null or u.id < :beforeId)
              and (:pattern is null
                   or lower(u.nickname) like :pattern escape '\\'
                   or u.id = :exactId)
            order by u.id desc
            """)
    List<User> search(
            @Param("pattern") String pattern,
            @Param("exactId") Long exactId,
            @Param("status") UserStatus status,
            @Param("beforeId") Long beforeId,
            Limit limit);
}

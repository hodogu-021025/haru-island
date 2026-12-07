package com.haruisland.admin.repository;

import com.haruisland.auth.domain.User;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 관리자 화면이 회원을 <b>읽기만</b> 하는 조회. 다른 기능의 엔티티는 읽기용으로만 참조할 수 있어서(CONVENTIONS.md), 저장·수정 메서드가 없는
 * {@link Repository}로 둔다. 회원 상태를 바꾸는 일(정지·해제)은 로그인 기능의 AuthFacade로 한다.
 */
public interface AdminUserRepository extends Repository<User, Long> {

    @Query("select u from User u where u.id in :ids")
    List<User> findAllByIdIn(@Param("ids") Collection<Long> ids);
}

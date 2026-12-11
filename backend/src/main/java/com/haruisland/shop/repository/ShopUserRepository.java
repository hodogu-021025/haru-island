package com.haruisland.shop.repository;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.domain.UserStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 관리자 결제 목록에 회원 이름을 붙이려고 회원을 <b>읽기만</b> 하는 조회. 다른 기능의 엔티티는 읽기용으로만 참조할 수 있어서(CONVENTIONS.md), 저장·수정
 * 메서드가 없는 {@link Repository}로 둔다.
 */
public interface ShopUserRepository extends Repository<User, Long> {

    boolean existsByIdAndStatus(Long id, UserStatus status);

    @Query("select u from User u where u.id in :ids")
    List<User> findAllByIdIn(@Param("ids") Collection<Long> ids);
}

package com.haruisland.island.repository;

import com.haruisland.auth.domain.User;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 섬 기능이 회원을 읽고 잠글 때 쓴다. 회원은 읽기용으로만 쓰고 바꾸지 않는다. */
public interface IslandUserRepository extends Repository<User, Long> {

    Optional<User> findById(Long id);

    /** 닉네임으로 회원 찾기. 닉네임은 대소문자를 무시하고 비교한다 (DB의 {@code lower(nickname)} unique 인덱스와 같은 기준). 탈퇴 회원은 닉네임이 없어 찾지 않는다. */
    @Query("select u from User u where lower(u.nickname) = lower(:nickname)")
    Optional<User> findByNicknameIgnoreCase(@Param("nickname") String nickname);

    /**
     * 초대·수락 때 관련된 회원 행을 id 순서대로 잠근다 (specs/island.md "동시 처리"). 섬 행을 잠근 뒤에 부른다.
     *
     * <p>같은 사람이 동시에 두 섬에 들어가거나, 섬원을 받으면서 다른 섬에 들어가는 것을 막는다.
     *
     * <p>{@code FOR UPDATE}가 아니라 {@code FOR NO KEY UPDATE}로 잠근다. 초대·수락끼리는 똑같이 서로 기다리지만, 이 회원을 가리키는 다른 테이블의 행을
     * 넣을 때(채팅, 일정, 재화 내역 등) PostgreSQL이 외래 키 확인으로 거는 {@code FOR KEY SHARE}와는 부딪히지 않는다.
     */
    @Query(value = "SELECT id FROM users WHERE id IN (:ids) ORDER BY id FOR NO KEY UPDATE", nativeQuery = true)
    List<Long> lockAll(@Param("ids") Collection<Long> ids);

    /**
     * 탈퇴한 회원인지. {@link #lockAll}로 잠근 뒤에 DB에서 다시 읽는다 (잠그기 전에 읽어 둔 회원은 그사이 커밋된 탈퇴를 모름).
     *
     * <p>회원 엔티티를 읽지 않고 상태만 세어서, 영속성 컨텍스트에 옛 값이 있어도 늘 DB의 값을 본다.
     */
    @Query(
            "select count(u) > 0 from User u where u.id = :id and u.status = com.haruisland.auth.domain.UserStatus.WITHDRAWN")
    boolean isWithdrawn(@Param("id") Long id);
}

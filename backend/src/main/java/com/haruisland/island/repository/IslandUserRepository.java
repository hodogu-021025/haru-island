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
     */
    @Query(value = "SELECT id FROM users WHERE id IN (:ids) ORDER BY id FOR UPDATE", nativeQuery = true)
    List<Long> lockAll(@Param("ids") Collection<Long> ids);
}

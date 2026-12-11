package com.haruisland.auth.repository;

import com.haruisland.auth.domain.User;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 회원 조회. 이메일·닉네임은 사용자가 입력한 값을 그대로 넘겨도 된다 (여기서 {@link User}와 같은 방식으로 정규화한다).
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /** 탈퇴하지 않은 회원. 탈퇴한 회원의 행은 남아 있지만, 로그인한 회원으로 다루는 곳에서는 없는 회원과 같게 본다. */
    default Optional<User> findNotWithdrawnById(Long id) {
        return findById(id).filter(user -> !user.isWithdrawn());
    }

    default Optional<User> findByEmail(String email) {
        return findByNormalizedEmail(User.normalizeEmail(email));
    }

    default boolean existsByEmail(String email) {
        return existsByNormalizedEmail(User.normalizeEmail(email));
    }

    /** 대소문자를 무시하고 찾는다 (닉네임 초대 등). */
    default Optional<User> findByNickname(String nickname) {
        return findByNormalizedNicknameIgnoreCase(User.normalizeNickname(nickname));
    }

    /** 대소문자를 무시하고 확인한다 (닉네임 중복 확인). */
    default boolean existsByNickname(String nickname) {
        return existsByNormalizedNicknameIgnoreCase(User.normalizeNickname(nickname));
    }

    @Query("select u from User u where u.email = :email")
    Optional<User> findByNormalizedEmail(@Param("email") String email);

    @Query("select count(u) > 0 from User u where u.email = :email")
    boolean existsByNormalizedEmail(@Param("email") String email);

    // lower(nickname)은 DB의 unique 인덱스(uk_users_nickname)와 같은 식이라 그 인덱스를 탄다.
    @Query("select u from User u where lower(u.nickname) = lower(:nickname)")
    Optional<User> findByNormalizedNicknameIgnoreCase(@Param("nickname") String nickname);

    @Query("select count(u) > 0 from User u where lower(u.nickname) = lower(:nickname)")
    boolean existsByNormalizedNicknameIgnoreCase(@Param("nickname") String nickname);

    /**
     * 회원 행을 잠그고 읽는다. 읽고 바꾼 뒤 저장하는 동안 다른 요청(관리자 정지, 권한 변경)이 끼어들면, 엔티티가 모든 컬럼을 다시 쓰면서 그 변경을
     * 덮어쓰기 때문이다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);
}

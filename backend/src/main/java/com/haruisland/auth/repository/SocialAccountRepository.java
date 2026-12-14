package com.haruisland.auth.repository;

import com.haruisland.auth.domain.SocialAccount;
import com.haruisland.auth.domain.SocialProvider;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 회원과 연결된 소셜 계정 조회. */
public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    Optional<SocialAccount> findByProviderAndProviderUserId(SocialProvider provider, String providerUserId);

    boolean existsByUserIdAndProvider(Long userId, SocialProvider provider);

    /** 탈퇴할 때 그 회원의 소셜 계정 연결을 모두 지운다. 그 뒤로 같은 구글 계정으로 새로 가입할 수 있다. */
    @Modifying
    @Query("delete from SocialAccount s where s.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}

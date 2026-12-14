package com.haruisland.chat.repository;

import com.haruisland.auth.domain.User;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 채팅 기능이 보낸 사람을 읽을 때 쓴다. 회원은 읽기용으로만 쓰고 바꾸지 않는다 (정지는 {@code AuthFacade}에 맡긴다). */
public interface ChatUserRepository extends Repository<User, Long> {

    Optional<User> findById(Long id);

    /**
     * 회원 행을 잠그고 읽는다. 경고를 주거나 신고 처리로 정지할 때 쓴다.
     *
     * <p>같은 회원에게 경고가 동시에 들어오면 나중 요청은 앞 트랜잭션이 끝날 때까지 여기서 기다린다. 잠그지 않으면 서로의
     * 경고를 보지 못한 채 세어, 경고가 설정값에 닿았는데 정지되지 않는다. 신고 행을 먼저 잠그고 그다음 회원을 잠근다
     * (회원 탈퇴의 지갑 → 섬 → 회원 순서와 엇갈리지 않는다).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    /** 신고 대상 회원이 있는지. 행을 읽어 올 필요가 없어 exists로 본다. */
    boolean existsById(Long id);

    /** 관리자 신고 목록에 이름을 붙일 때, 한 쪽에 나오는 회원을 한 번에 읽는다 (행마다 조회하지 않게). */
    List<User> findAllByIdIn(Collection<Long> ids);
}

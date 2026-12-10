package com.haruisland.chat.repository;

import com.haruisland.auth.domain.User;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** 채팅 기능이 보낸 사람을 읽을 때 쓴다. 회원은 읽기용으로만 쓰고 바꾸지 않는다. */
public interface ChatUserRepository extends Repository<User, Long> {

    Optional<User> findById(Long id);

    /** 신고 대상 회원이 있는지. 행을 읽어 올 필요가 없어 exists로 본다. */
    boolean existsById(Long id);

    /** 관리자 신고 목록에 이름을 붙일 때, 한 쪽에 나오는 회원을 한 번에 읽는다 (행마다 조회하지 않게). */
    List<User> findAllByIdIn(Collection<Long> ids);
}

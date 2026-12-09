package com.haruisland.chat.repository;

import com.haruisland.auth.domain.User;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** 채팅 기능이 보낸 사람을 읽을 때 쓴다. 회원은 읽기용으로만 쓰고 바꾸지 않는다. */
public interface ChatUserRepository extends Repository<User, Long> {

    Optional<User> findById(Long id);
}

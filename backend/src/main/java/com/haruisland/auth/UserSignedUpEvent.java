package com.haruisland.auth;

/**
 * 회원이 가입했을 때 발행하는 이벤트 (자체 가입, 구글 가입 모두).
 *
 * <p>가입과 <b>같은 트랜잭션 안에서</b> 회원을 저장한 직후 발행한다. 가입 때 함께 만들어야 하는 것(내 섬, 지갑)은 각 기능이 {@code
 * @EventListener}로 받아 만든다. 리스너에서 예외가 나면 가입도 취소된다. 커밋 뒤에 실행하는 {@code @TransactionalEventListener}는 쓰지
 * 않는다 (가입은 됐는데 섬·지갑이 없는 회원이 생길 수 있음). 받는 법은 specs/users.md에 있다.
 *
 * @param userId 가입한 회원의 id
 * @param nickname 가입할 때 정한 닉네임 (정규화된 값). 내 섬 이름 기본값("{닉네임}의 섬")에 쓴다
 */
public record UserSignedUpEvent(Long userId, String nickname) {}

package com.haruisland.chat.service;

import com.haruisland.chat.repository.WarningRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 경고 (specs/admin.md "경고"). 신고 처리로 쌓이고, 3회가 되면 자동 정지한다. */
@Service
@RequiredArgsConstructor
public class WarningService {

    private final WarningRepository warningRepository;

    /**
     * 그 회원이 지금까지 받은 경고 수. 관리자 회원 상세의 "받은 경고"가 {@code ChatFacade}로 읽는다 (specs/admin.md "회원 상세").
     *
     * <p>확인했는지와 상관없이 전부 센다. 확인은 배너를 닫았다는 뜻일 뿐, 경고가 없어지는 것은 아니다.
     */
    @Transactional(readOnly = true)
    public long countOf(Long userId) {
        return warningRepository.countByUserId(userId);
    }
}

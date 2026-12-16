package com.haruisland.chat.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.chat.domain.BannedWord;
import com.haruisland.chat.dto.BannedWordListResponse;
import com.haruisland.chat.dto.BannedWordResponse;
import com.haruisland.chat.repository.BannedWordRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.error.ConstraintNames;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 금칙어 관리: 목록·등록·삭제 (specs/admin.md "금칙어"). 고치는 기능은 없다 (지우고 다시 등록한다).
 *
 * <p>등록·삭제는 조치 이력에 남기고, 커밋된 뒤 {@link BannedWordReloader}가 메모리의 목록을 다시 읽는다.
 */
@Service
@RequiredArgsConstructor
public class BannedWordService {

    /** banned_words의 단어 unique 제약 이름 (마이그레이션과 맞춘다). */
    private static final String WORD_CONSTRAINT = "uq_banned_words_word";

    /** 금칙어 전용 에러 코드는 없다. 관리자 화면 한 곳에서만 나는 오류라 공통 {@code 409 CONFLICT}에 문구만 바꿔 준다. */
    private static final String DUPLICATE_MESSAGE = "이미 등록된 금칙어입니다";

    private final BannedWordRepository bannedWordRepository;
    private final AdminFacade adminFacade;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public BannedWordListResponse list() {
        return new BannedWordListResponse(bannedWordRepository.findAllByOrderByWordAsc().stream()
                .map(BannedWordResponse::from)
                .toList());
    }

    /**
     * 금칙어를 등록한다. 앞뒤 공백을 빼고 소문자로 바꿔 저장하므로 "Fuck"과 " fuck "은 같은 말이다.
     *
     * @throws BusinessException 이미 등록된 말이면 {@code 409 CONFLICT}
     */
    @Transactional
    public BannedWordResponse register(Long adminId, String word) {
        // DB에도 unique가 있지만 그건 동시 요청용 마지막 방패다. 보통은 여기서 걸러 409를 돌려준다 (ReportService와 같은 방식).
        if (bannedWordRepository.existsByWord(BannedWord.normalize(word))) {
            throw new BusinessException(CommonErrorCode.CONFLICT, DUPLICATE_MESSAGE);
        }
        BannedWord saved = save(BannedWord.register(word, adminId));

        // 지운 뒤에는 행이 없어 이력만 보고는 무슨 말이었는지 알 수 없다. 그래서 사유 칸에 말을 남긴다 (공지가 제목을 남기는 것과 같다).
        adminFacade.recordAction(
                adminId, AdminActionType.BANNED_WORD_ADD, AdminTargetType.BANNED_WORD, saved.getId(), saved.getWord());
        events.publishEvent(new BannedWordsChangedEvent());
        return BannedWordResponse.from(saved);
    }

    /**
     * 금칙어를 지운다.
     *
     * @throws BusinessException 없는 금칙어면 {@code 404 NOT_FOUND}. 다른 관리자가 방금 지운 경우도 같다
     */
    @Transactional
    public void delete(Long adminId, Long id) {
        // 잠그고 읽는다. 동시에 같은 말을 지우는 뒤의 요청은 앞의 것이 끝난 뒤 "없음"을 보고 404가 된다 (이력도 한 번만 남는다).
        BannedWord bannedWord = bannedWordRepository
                .findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "금칙어를 찾을 수 없습니다"));
        bannedWordRepository.delete(bannedWord);

        adminFacade.recordAction(
                adminId, AdminActionType.BANNED_WORD_DELETE, AdminTargetType.BANNED_WORD, id, bannedWord.getWord());
        events.publishEvent(new BannedWordsChangedEvent());
    }

    /**
     * 저장하고 바로 DB에 보낸다. 두 관리자가 동시에 같은 말을 등록하면 둘 다 existsByWord를 통과하고 한쪽이 unique에 걸리는데, 그때도 먼저 거른 것과 같은
     * 응답을 준다 (SignupService와 같은 방식).
     */
    private BannedWord save(BannedWord bannedWord) {
        try {
            return bannedWordRepository.saveAndFlush(bannedWord);
        } catch (DataIntegrityViolationException e) {
            if (WORD_CONSTRAINT.equals(ConstraintNames.of(e))) {
                throw new BusinessException(CommonErrorCode.CONFLICT, DUPLICATE_MESSAGE);
            }
            throw e;
        }
    }
}

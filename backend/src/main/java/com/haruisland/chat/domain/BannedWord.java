package com.haruisland.chat.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 금칙어 한 개 (specs/admin.md "금칙어"). 관리자가 등록하고 지운다. 고치는 기능은 없다 (지우고 다시 등록한다).
 *
 * <p>메시지를 막지 않고 금칙어 부분만 {@code ***}로 가려서 전달한다. 가리는 일은 이 표를 메모리에 올려 둔 쪽이 하고, 여기는 저장할 모양만 정한다.
 */
@Entity
@Table(name = "banned_words")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BannedWord extends BaseTimeEntity {

    /** 금칙어 최대 길이. DB 컬럼(VARCHAR(50))과 맞춘다. */
    public static final int WORD_MAX_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 앞뒤 공백을 뺀 소문자. DB의 CHECK와 unique가 같은 모양을 요구한다. */
    @Column(nullable = false, length = WORD_MAX_LENGTH, updatable = false)
    private String word;

    /**
     * 등록한 관리자. 마이그레이션으로 넣은 기본 금칙어는 null이다 (그때는 가리킬 관리자가 없다).
     *
     * <p>관리자가 등록할 때는 반드시 남긴다. {@link #register}가 null을 받지 않는다.
     */
    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    private BannedWord(String word, Long adminId) {
        this.word = normalize(word);
        this.createdBy = Objects.requireNonNull(adminId, "adminId");
    }

    /** 관리자가 금칙어를 등록한다. 저장할 모양으로 바꿔서 담는다 (빈 값·길이 검사는 요청 DTO에서 한다). */
    public static BannedWord register(String word, Long adminId) {
        return new BannedWord(word, adminId);
    }

    /**
     * 저장하고 찾을 때 쓰는 모양으로 바꾼다: 앞뒤 공백을 빼고, 자모로 풀어 쓴 한글은 합치고(NFC), 소문자로.
     *
     * <p>등록할 때와 이미 있는 말인지 물을 때 같은 메서드를 써야 "Fuck"과 "fuck"이 같은 말이 된다. {@code Locale.ROOT}를 주지 않으면
     * 서버 언어 설정에 따라 결과가 달라진다 (터키어 설정에서는 I가 점 없는 ı로 바뀐다).
     */
    public static String normalize(String word) {
        return Normalizer.normalize(Objects.requireNonNull(word, "word").strip(), Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT);
    }
}

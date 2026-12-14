package com.haruisland.chat.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 금칙어를 저장할 모양으로 바꾸는 규칙을 확인한다. DB의 CHECK(앞뒤 공백 없음, 소문자)와 같아야 한다. */
class BannedWordTest {

    @Test
    @DisplayName("앞뒤 공백을 빼고 소문자로 바꿔 담는다")
    void normalizesOnRegister() {
        BannedWord word = BannedWord.register("  FuCk  ", 1L);

        assertThat(word.getWord()).isEqualTo("fuck");
        assertThat(word.getCreatedBy()).isEqualTo(1L);
    }

    @Test
    @DisplayName("한글은 그대로 두고, 가운데 공백도 그대로 둔다")
    void keepsKoreanAndInnerSpaces() {
        assertThat(BannedWord.normalize(" 나쁜 말 ")).isEqualTo("나쁜 말");
    }

    @Test
    @DisplayName("서버 언어 설정이 터키어여도 I는 i가 된다")
    void sameResultInTurkishLocale() {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            assertThat(BannedWord.normalize("FIRE")).isEqualTo("fire");
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    @DisplayName("등록한 관리자가 없으면 만들 수 없다")
    void requiresAdmin() {
        assertThatThrownBy(() -> BannedWord.register("fuck", null)).isInstanceOf(NullPointerException.class);
    }
}

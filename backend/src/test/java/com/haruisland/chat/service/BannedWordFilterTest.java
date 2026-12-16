package com.haruisland.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.haruisland.chat.domain.BannedWord;
import com.haruisland.chat.repository.BannedWordRepository;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 금칙어 가리기 규칙을 확인한다 (specs/admin.md "금칙어").
 *
 * <p>앱을 띄우지 않는다. 리포지토리를 가짜로 두고 금칙어 목록만 정해 준다. 실제로 보낸 메시지가 가려지는지는 {@code ChatSendTest}에서 본다.
 */
class BannedWordFilterTest {

    private static final long ADMIN = 1L;

    private final BannedWordRepository repository = mock(BannedWordRepository.class);

    @Test
    @DisplayName("금칙어 부분만 ***로 바꾸고 나머지는 그대로 둔다")
    void masksOnlyTheWord() {
        BannedWordFilter filter = filterWith("바보");

        assertThat(filter.mask("야 이 바보야 그만해")).isEqualTo("야 이 ***야 그만해");
    }

    @Test
    @DisplayName("대소문자를 섞어 써도 가린다")
    void ignoresCase() {
        BannedWordFilter filter = filterWith("bad");

        assertThat(filter.mask("BAD Bad bAd")).isEqualTo("*** *** ***");
    }

    @Test
    @DisplayName("여러 번 나오면 전부 가리고, 붙여 써도 가린다")
    void masksEveryOccurrence() {
        BannedWordFilter filter = filterWith("bad");

        assertThat(filter.mask("badbad 그리고 bad")).isEqualTo("****** 그리고 ***");
    }

    @Test
    @DisplayName("금칙어가 몇 글자든 ***는 세 개다")
    void maskLengthIsFixed() {
        BannedWordFilter filter = filterWith("a", "아주긴금칙어");

        assertThat(filter.mask("a")).isEqualTo("***");
        assertThat(filter.mask("아주긴금칙어")).isEqualTo("***");
    }

    @Test
    @DisplayName("긴 금칙어부터 본다 (bad와 badword가 있으면 badword가 ***word로 남지 않는다)")
    void prefersLongerWord() {
        BannedWordFilter filter = filterWith("bad", "badword");

        assertThat(filter.mask("badword")).isEqualTo("***");
    }

    @Test
    @DisplayName("글자 사이에 폭 없는 글자를 끼워도 가리고, 끼운 글자까지 함께 지운다")
    void masksThroughZeroWidthCharacters() {
        BannedWordFilter filter = filterWith("bad", "바보");

        // 폭 없는 공백, 폭 없는 이음, 소프트 하이픈, 글자 모양 선택자
        assertThat(filter.mask("so b\u200Bad")).isEqualTo("so ***");
        assertThat(filter.mask("B\u200D\u200Ba\u00ADD!")).isEqualTo("***!");
        assertThat(filter.mask("바\uFE0F보야")).isEqualTo("***야");
        assertThat(filter.contains("b\u200Bad")).isTrue();
    }

    @Test
    @DisplayName("띄어 쓴 말과 금칙어 앞뒤의 폭 없는 글자는 건드리지 않는다")
    void doesNotSkipVisibleGapsOrOuterZeroWidth() {
        BannedWordFilter filter = filterWith("bad");

        // 빈칸으로 보이는 글자(공백, 한글 채움 문자)까지 건너뛰면 평범한 말이 금칙어로 잡힌다.
        assertThat(filter.mask("b ad")).isEqualTo("b ad");
        assertThat(filter.mask("b\u3164ad")).isEqualTo("b\u3164ad");
        assertThat(filter.contains("b ad")).isFalse();
        // 금칙어 밖의 폭 없는 글자는 그대로 남는다 (가족 이모지처럼 이음 문자를 쓰는 글이 깨지지 않게).
        assertThat(filter.mask("\u200Bbad\u200B")).isEqualTo("\u200B***\u200B");
        assertThat(filter.mask("ba\u200B")).isEqualTo("ba\u200B");
    }

    @Test
    @DisplayName("금칙어가 없는 글과 금칙어가 하나도 등록되지 않은 때는 그대로 둔다")
    void leavesCleanContent() {
        assertThat(filterWith("bad").mask("안녕하세요")).isEqualTo("안녕하세요");
        assertThat(filterWith().mask("bad")).isEqualTo("bad");
    }

    @Test
    @DisplayName("이모지가 옆에 있어도 깨지지 않는다")
    void keepsEmoji() {
        BannedWordFilter filter = filterWith("bad");

        assertThat(filter.mask("😀bad😀")).isEqualTo("😀***😀");
    }

    @Test
    @DisplayName("소문자로 바꾸면 길이가 달라지는 글자가 앞에 있어도 가릴 위치가 어긋나지 않는다")
    void keepsPositionAfterLengthChangingLetter() {
        BannedWordFilter filter = filterWith("bad");

        // "İ"(U+0130)는 소문자로 바꾸면 두 글자가 된다. 글 전체를 소문자로 바꿔서 찾으면 뒤가 한 칸씩 밀린다.
        assertThat(filter.mask("İİ bad 끝")).isEqualTo("İİ *** 끝");
    }

    @Test
    @DisplayName("처음 쓸 때 한 번만 읽고, reload 해야 바뀐 목록을 본다")
    void readsOnceUntilReload() {
        BannedWordFilter filter = filterWith("bad");

        assertThat(filter.mask("bad ugly")).isEqualTo("*** ugly");
        filter.mask("한 번 더");
        verify(repository, times(1)).findAllByOrderByWordAsc();

        given(repository.findAllByOrderByWordAsc()).willReturn(List.of(BannedWord.register("ugly", ADMIN)));
        assertThat(filter.mask("bad ugly")).isEqualTo("*** ugly");

        filter.reload();
        assertThat(filter.mask("bad ugly")).isEqualTo("bad ***");
    }

    @Test
    @DisplayName("한글을 자모로 풀어 써도(NFD) 가린다. 화면에는 같은 글자로 보인다")
    void masksDecomposedHangul() {
        BannedWordFilter filter = filterWith("바보");
        String decomposed = java.text.Normalizer.normalize("바보", java.text.Normalizer.Form.NFD);

        assertThat(decomposed).isNotEqualTo("바보");
        assertThat(filter.mask("야 이 " + decomposed + "야")).isEqualTo("야 이 ***야");
        assertThat(filter.contains("왕" + decomposed)).isTrue();
    }

    @Test
    @DisplayName("자모로 풀어 쓴 채 저장된 금칙어도 맞춘다")
    void matchesWordStoredDecomposed() {
        BannedWordFilter filter = filterWith(java.text.Normalizer.normalize("바보", java.text.Normalizer.Form.NFD));

        assertThat(filter.mask("이 바보야")).isEqualTo("이 ***야");
    }

    @Test
    @DisplayName("contains: 금칙어가 낱말 안에 끼어 있어도, 대소문자가 달라도 찾는다")
    void containsFindsWordAnywhere() {
        BannedWordFilter filter = filterWith("bad", "바보");

        assertThat(filter.contains("SuperBadGuy")).isTrue();
        assertThat(filter.contains("왕바보1")).isTrue();
    }

    @Test
    @DisplayName("contains: 금칙어가 없거나 등록된 금칙어가 하나도 없으면 거짓이다")
    void containsIsFalseForCleanContent() {
        assertThat(filterWith("bad").contains("하루섬지기")).isFalse();
        assertThat(filterWith().contains("bad")).isFalse();
    }

    private BannedWordFilter filterWith(String... words) {
        given(repository.findAllByOrderByWordAsc())
                .willReturn(Stream.of(words)
                        .map(word -> BannedWord.register(word, ADMIN))
                        .toList());
        return new BannedWordFilter(repository);
    }
}

package com.haruisland.chat.service;

import com.haruisland.chat.domain.BannedWord;
import com.haruisland.chat.repository.BannedWordRepository;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 금칙어를 메모리에 들고 있다가 글에서 그 부분만 {@code ***}로 가린다 (specs/admin.md "금칙어").
 *
 * <p>메시지를 막지 않는다. 원문은 그대로 저장하고 <b>내보낼 때만</b> 가린다. 신고를 처리하는 관리자는 무슨 말이었는지 봐야 하기 때문이다.
 * 그래서 금칙어를 새로 등록하면 예전 메시지도 같이 가려지고, 지우면 다시 보인다.
 *
 * <p>메시지마다 DB를 읽지 않으려고 목록을 메모리에 둔다. 처음 쓸 때 한 번 읽고, 관리자가 금칙어를 바꾸면 {@link #reload}로 다시 읽는다.
 */
@Component
@RequiredArgsConstructor
public class BannedWordFilter {

    /** 금칙어 대신 보여 주는 글자. 금칙어가 몇 글자든 항상 세 개다 (길이를 그대로 보여 주면 무슨 말인지 짐작할 수 있다). */
    public static final String MASK = "***";

    private final BannedWordRepository bannedWordRepository;

    /**
     * 긴 것부터 놓은 금칙어. 아직 읽지 않았으면 null이다.
     *
     * <p>여러 요청이 동시에 읽고 {@link #reload}가 통째로 바꿔 끼우므로 {@code volatile}을 붙인다. 붙이지 않으면 바꾼 목록을 다른
     * 스레드가 한동안 보지 못할 수 있다. 목록 자체는 고칠 수 없는 리스트라 읽는 중에 바뀌지 않는다.
     */
    private volatile List<String> words;

    /**
     * 금칙어가 들어 있는 부분만 {@link #MASK}로 바꾼다. 대소문자는 구분하지 않는다.
     *
     * <p>글 전체를 소문자로 바꿔 놓고 찾지 않는다. 소문자로 바꾸면 글자 수가 달라지는 문자가 있어, 찾은 위치가 원문과 어긋난다. 원문의
     * 각 위치에서 금칙어로 시작하는지를 대소문자 무시하고 본다.
     *
     * <p>글자 사이에 낀 <b>폭 없는 글자</b>(U+200B 같은 서식 문자)는 건너뛰고 맞춘다. 화면에는 금칙어 그대로 보이는데 가려지지 않는 것을
     * 막는다. 걸리면 끼워 넣은 글자까지 한꺼번에 {@link #MASK}로 바꾼다.
     *
     * <p>한글을 자모로 풀어 쓴 글(NFD)은 화면에는 같은 글자로 보이는데 글자 단위로는 다르다. 그래서 합친 모양(NFC)으로 바꿔 놓고
     * 찾는다. 금칙어가 있으면 돌려주는 글도 합친 모양이다 (보이는 글자는 같다).
     */
    public String mask(String content) {
        List<String> current = words();
        if (current.isEmpty()) {
            return content;
        }
        content = composed(content);

        StringBuilder masked = new StringBuilder(content.length());
        int at = 0;
        while (at < content.length()) {
            int end = matchEnd(content, at, current);
            if (end < 0) {
                masked.append(content.charAt(at));
                at++;
            } else {
                masked.append(MASK);
                at = end;
            }
        }
        return masked.toString();
    }

    /**
     * 금칙어가 하나라도 들어 있는지. {@link #mask}와 같은 기준으로 찾는다 (대소문자 무시, 낱말 안에 끼어 있어도 찾는다).
     *
     * <p>가려서 내보낼 수 없는 값에 쓴다. 닉네임은 가리지 않고 가입할 때 거부한다 (specs/admin.md "금칙어").
     */
    public boolean contains(String content) {
        List<String> current = words();
        content = composed(content);
        for (int at = 0; at < content.length(); at++) {
            if (matchEnd(content, at, current) >= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * DB에서 금칙어를 다시 읽는다. 금칙어를 등록하거나 지운 뒤에 부른다.
     *
     * <p>한 번에 하나씩만 읽는다. 관리자 둘이 거의 동시에 바꿨을 때 먼저 읽은 쪽이 나중에 끼워 넣어 옛 목록이 남지 않게 한다.
     */
    public synchronized void reload() {
        words = bannedWordRepository.findAllByOrderByWordAsc().stream()
                .map(BannedWord::getWord)
                // 합친 모양이 아닌 채 저장된 말이 있어도 맞게 한다 (등록할 때도 합친다. BannedWord.normalize).
                .map(BannedWordFilter::composed)
                // 빈 말은 DB의 CHECK가 막지만, 들어오면 mask가 제자리에서 맴돌게 되므로 여기서도 거른다.
                .filter(word -> !word.isEmpty())
                // 긴 것부터 본다. "bad"와 "badword"가 둘 다 있을 때 "badword"가 "***word"로 남지 않게 한다.
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
    }

    /** 자모로 풀어 쓴 한글을 합친 모양(NFC)으로. 이미 합친 글은 그대로 돌려준다. */
    private static String composed(String text) {
        return Normalizer.isNormalized(text, Normalizer.Form.NFC)
                ? text
                : Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    private List<String> words() {
        if (words == null) {
            reload();
        }
        return words;
    }

    /** {@code content}의 {@code at} 위치에서 시작하는 금칙어가 끝나는 자리(그 다음 위치). 없으면 -1. */
    private static int matchEnd(String content, int at, List<String> words) {
        for (String word : words) {
            int end = matchEnd(content, at, word);
            if (end >= 0) {
                return end;
            }
        }
        return -1;
    }

    /**
     * {@code content}의 {@code at}에서 {@code word}가 시작하면 끝나는 자리, 아니면 -1. 대소문자를 무시하고, 금칙어의 글자 사이에 낀 폭 없는
     * 글자는 건너뛴다. 첫 글자는 금칙어의 첫 글자여야 한다 (폭 없는 글자에서 시작하지 않는다).
     */
    private static int matchEnd(String content, int at, String word) {
        int position = at;
        int matched = 0;
        while (matched < word.length()) {
            if (position >= content.length()) {
                return -1;
            }
            if (content.regionMatches(true, position, word, matched, 1)) {
                position++;
                matched++;
                continue;
            }
            int codePoint = content.codePointAt(position);
            if (matched == 0 || !isZeroWidth(codePoint)) {
                return -1;
            }
            position += Character.charCount(codePoint);
        }
        return position;
    }

    /**
     * 화면에 자리를 차지하지 않는 글자: 서식 문자(Cf. 폭 없는 공백 U+200B, 폭 없는 이음 U+200D, 소프트 하이픈 U+00AD 등), 결합 자소
     * 이음(U+034F), 글자 모양 선택자(U+FE00~U+FE0F).
     *
     * <p>공백이나 한글 채움 문자처럼 <b>빈칸으로 보이는</b> 글자는 넣지 않는다. 그것까지 건너뛰면 띄어 쓴 평범한 말이 금칙어로 잡힌다.
     */
    private static boolean isZeroWidth(int codePoint) {
        return Character.getType(codePoint) == Character.FORMAT
                || codePoint == 0x034F
                || (codePoint >= 0xFE00 && codePoint <= 0xFE0F);
    }
}

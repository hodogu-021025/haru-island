package com.haruisland.chat.service;

import com.haruisland.chat.domain.BannedWord;
import com.haruisland.chat.repository.BannedWordRepository;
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
     */
    public String mask(String content) {
        List<String> current = words();
        if (current.isEmpty()) {
            return content;
        }

        StringBuilder masked = new StringBuilder(content.length());
        int at = 0;
        while (at < content.length()) {
            String found = wordAt(content, at, current);
            if (found == null) {
                masked.append(content.charAt(at));
                at++;
            } else {
                masked.append(MASK);
                at += found.length();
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
        for (int at = 0; at < content.length(); at++) {
            if (wordAt(content, at, current) != null) {
                return true;
            }
        }
        return false;
    }

    /** DB에서 금칙어를 다시 읽는다. 금칙어를 등록하거나 지운 뒤에 부른다. */
    public void reload() {
        words = bannedWordRepository.findAllByOrderByWordAsc().stream()
                .map(BannedWord::getWord)
                // 빈 말은 DB의 CHECK가 막지만, 들어오면 mask가 제자리에서 맴돌게 되므로 여기서도 거른다.
                .filter(word -> !word.isEmpty())
                // 긴 것부터 본다. "bad"와 "badword"가 둘 다 있을 때 "badword"가 "***word"로 남지 않게 한다.
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
    }

    private List<String> words() {
        if (words == null) {
            reload();
        }
        return words;
    }

    /** {@code content}의 {@code at} 위치에서 시작하는 금칙어. 없으면 null. */
    private static String wordAt(String content, int at, List<String> words) {
        for (String word : words) {
            if (content.regionMatches(true, at, word, 0, word.length())) {
                return word;
            }
        }
        return null;
    }
}

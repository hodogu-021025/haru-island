package com.haruisland.chat.dto;

import java.util.Set;

/**
 * 채팅 기능의 글 검사({@link ChatContent}, {@link ReportDescription}, {@link BannedWordText})가 함께 쓰는 글자 판별.
 *
 * <p>검사마다 같은 목록을 따로 들고 있으면 한 곳만 고치고 다른 곳을 빠뜨린다. 목록과 범위는 여기 한 곳에만 둔다.
 * {@code admin.dto.PlainText}에도 같은 목록이 있지만 다른 기능의 하위 패키지라 쓸 수 없다 (ArchitectureRulesTest).
 *
 * <p>금칙어를 찾을 때 건너뛰는 글자({@code BannedWordFilter}의 폭 없는 글자)는 여기에 넣지 않았다. 그쪽은 "자리를 차지하지 않는 글자"만 보고,
 * 빈칸으로 보이는 글자는 일부러 뺀다. 기준이 달라서 합치면 안 된다.
 */
final class TextCharacters {

    /** 글자(Lo)로 분류되지만 화면에 아무것도 그리지 않는 한글 채움 문자와 빈 점자. */
    private static final Set<Integer> BLANK_LETTERS = Set.of(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800);

    private TextCharacters() {}

    /** 공백·서식 문자(Cf)·채움 문자처럼 화면에 보이는 것이 없는 글자. */
    static boolean isInvisible(int codePoint) {
        return Character.isWhitespace(codePoint)
                || Character.isSpaceChar(codePoint)
                || Character.getType(codePoint) == Character.FORMAT
                || BLANK_LETTERS.contains(codePoint);
    }

    /** 글자 방향을 바꾸는 문자와, 줄바꿈·탭을 뺀 제어 문자(NUL, 백스페이스, ESC 등)를 막는다. */
    static boolean isForbidden(int codePoint) {
        if (isDirectionControl(codePoint)) {
            return true;
        }
        if (!Character.isISOControl(codePoint)) {
            return false;
        }
        return codePoint != '\n' && codePoint != '\r' && codePoint != '\t';
    }

    /** 글자 방향을 바꾸는 문자: 방향 끼워 넣기·덮어쓰기(U+202A~U+202E)와 방향 떼어 놓기(U+2066~U+2069). */
    static boolean isDirectionControl(int codePoint) {
        return (codePoint >= 0x202A && codePoint <= 0x202E) || (codePoint >= 0x2066 && codePoint <= 0x2069);
    }
}

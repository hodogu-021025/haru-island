package com.haruisland.record.domain;

/**
 * 하루 기록의 기분. 이모지는 프론트가 정한다 (서버는 이름만 저장한다).
 *
 * <p>값을 늘리거나 바꾸면 DB 제약({@code ck_daily_records_mood})도 새 마이그레이션으로 함께 고친다.
 */
public enum Mood {
    GREAT,
    GOOD,
    OKAY,
    TIRED,
    SAD,
    ANGRY
}

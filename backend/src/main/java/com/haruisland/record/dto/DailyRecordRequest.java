package com.haruisland.record.dto;

import com.haruisland.record.domain.Mood;
import jakarta.validation.constraints.NotNull;

/** 하루 기록 쓰기·고치기. 날짜는 경로에 있다. 한 줄({@code content})은 없어도 된다. */
public record DailyRecordRequest(
        @NotNull Mood mood, @RecordContent String content) {}

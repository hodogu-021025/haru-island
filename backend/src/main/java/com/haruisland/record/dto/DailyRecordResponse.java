package com.haruisland.record.dto;

import com.haruisland.record.domain.DailyRecord;
import com.haruisland.record.domain.Mood;
import java.time.LocalDate;

public record DailyRecordResponse(LocalDate date, Mood mood, String content) {

    public static DailyRecordResponse from(DailyRecord record) {
        return new DailyRecordResponse(record.getRecordDate(), record.getMood(), record.getContent());
    }
}

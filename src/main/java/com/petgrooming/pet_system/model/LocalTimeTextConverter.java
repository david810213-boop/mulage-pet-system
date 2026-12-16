package com.petgrooming.pet_system.model;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.LocalTime;

/**
 * 時間存成 HH:mm 文字。設定值由遷移檔的 SQL 寫入、由程式讀取，
 * 用 TIME 欄位時兩邊可能各自套用不同的連線時區，文字就沒有這個問題。
 */
@Converter
public class LocalTimeTextConverter implements AttributeConverter<LocalTime, String> {

    @Override
    public String convertToDatabaseColumn(LocalTime time) {
        return time == null ? null : time.toString();
    }

    @Override
    public LocalTime convertToEntityAttribute(String text) {
        return text == null || text.isBlank() ? null : LocalTime.parse(text);
    }
}

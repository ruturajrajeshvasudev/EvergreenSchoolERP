package com.example.evergreenschool.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.format.support.DefaultFormattingConversionService;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DateInputConfigTest {

    private record Body(LocalDate date) {
    }

    private final JsonMapper json = JsonMapper.builder()
            .addModule(new DateInputConfig().dateRangeModule())
            .build();

    private final DefaultFormattingConversionService url =
            new DefaultFormattingConversionService();

    DateInputConfigTest() {
        new DateInputConfig().addFormatters(url);
    }

    @Test
    void acceptsNormalDates() {

        LocalDate date = LocalDate.of(2026, 12, 27);

        assertEquals(date, body("2026-12-27"));
        assertEquals(date, url.convert("2026-12-27", LocalDate.class));
        assertEquals(YearMonth.of(2026, 12), url.convert("2026-12", YearMonth.class));
        assertNull(url.convert("", LocalDate.class));
        assertNull(url.convert("", YearMonth.class));
        assertNull(json.readValue("{\"date\":null}", Body.class).date());
    }

    @ParameterizedTest
    @CsvSource({
            "0026-12-27, 0026-12",
            "1899-12-31, 1899-12",
            "+10000-01-01, +10000-01",
            "-999999999-01-01, -999999999-01"
    })
    void refusesDatesOutOfRange(String date, String month) {

        assertThrows(InvalidFormatException.class, () -> body(date));
        assertThrows(ConversionFailedException.class, () -> url.convert(date, LocalDate.class));
        assertThrows(ConversionFailedException.class, () -> url.convert(month, YearMonth.class));
    }

    private LocalDate body(String date) {
        return json.readValue("{\"date\":\"" + date + "\"}", Body.class).date();
    }
}

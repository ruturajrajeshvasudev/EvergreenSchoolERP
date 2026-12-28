package com.example.evergreenschool.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.deser.std.StdScalarDeserializer;
import tools.jackson.databind.ext.javatime.deser.LocalDateDeserializer;
import tools.jackson.databind.module.SimpleModule;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Accepts only dates from 1900 to 9999, in every request body and URL. Others are a
 * typing mistake such as 0026-12-27, or a date that MySQL cannot store. They answer 400.
 */
@Configuration
public class DateInputConfig implements WebMvcConfigurer {

    private static final int FIRST_YEAR = 1900;
    private static final int LAST_YEAR = 9999;


    @Bean
    public JacksonModule dateRangeModule() {

        return new SimpleModule("date-range")
                .addDeserializer(LocalDate.class, new DateDeserializer());
    }


    // An empty value, such as "?from=", counts as left out

    @Override
    public void addFormatters(FormatterRegistry registry) {

        registry.addConverter(String.class, LocalDate.class, text -> {

            if (text.isBlank()) {
                return null;
            }

            LocalDate date = LocalDate.parse(text.strip());
            requireRange(date.getYear());
            return date;
        });

        registry.addConverter(String.class, YearMonth.class, text -> {

            if (text.isBlank()) {
                return null;
            }

            YearMonth month = YearMonth.parse(text.strip());
            requireRange(month.getYear());
            return month;
        });
    }


    private static boolean isInRange(int year) {
        return year >= FIRST_YEAR && year <= LAST_YEAR;
    }

    private static void requireRange(int year) {

        if (!isInRange(year)) {
            throw new IllegalArgumentException("Year out of range: " + year);
        }
    }


    private static final class DateDeserializer extends StdScalarDeserializer<LocalDate> {

        private DateDeserializer() {
            super(LocalDate.class);
        }

        @Override
        public LocalDate deserialize(JsonParser parser, DeserializationContext context) {

            // Jackson would read 7 as the 7th day after 1970-01-01
            if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                throw context.weirdNumberException(
                        parser.getNumberValue(), LocalDate.class, "a date must be a text");
            }

            LocalDate date = LocalDateDeserializer.INSTANCE.deserialize(parser, context);

            if (date != null && !isInRange(date.getYear())) {
                throw context.weirdStringException(
                        date.toString(), LocalDate.class, "year out of range");
            }

            return date;
        }
    }
}

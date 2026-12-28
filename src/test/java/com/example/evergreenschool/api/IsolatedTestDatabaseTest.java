package com.example.evergreenschool.api;

import com.example.evergreenschool.api.support.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import static org.assertj.core.api.Assertions.assertThat;

/** The tests delete their database, so this is the most important test for real data. */
class IsolatedTestDatabaseTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "jdbc:mysql://localhost:3306/evergreen_school",
            "jdbc:mysql://localhost:3306/",
            "jdbc:mysql://localhost:3306/my_evergreen_test",
            "jdbc:mysql://db.example.com:3306/evergreen_test",
            "jdbc:mysql://localhost.example.com/evergreen_test",
            "jdbc:mysql://localhost:3306/evergreen_test?createDatabaseIfNotExist=true",
            "jdbc:mysql://localhost,db.example.com/evergreen_test"})
    void everyOtherDatabaseIsRefused(String url) {
        org.assertj.core.api.Assertions.assertThatIllegalStateException()
                .isThrownBy(() -> IsolatedTestDatabase.requireTestDatabase(url))
                .withMessageContaining("Refused");
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc:mysql://localhost:3306/evergreen_test",
            "jdbc:mysql://127.0.0.1/evergreen_test_2"})
    void aLocalTestDatabaseIsAccepted(String url) {
        assertThat(IsolatedTestDatabase.requireTestDatabase(url).matches()).isTrue();
    }
}

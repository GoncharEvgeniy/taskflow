package com.taskflow.project;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProjectRequestTest {

    private static final String NAME_REQUIRED = "name: Name is required";
    private static final String NAME_TOO_LONG = "name: Name must be at most 100 characters";
    private static final String DESCRIPTION_TOO_LONG = "description: Description must be at most 1,000 characters";
    private static final String EMOJI = "😀";

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "   ", "\u00A0", "\t", "\u00A0\t\r\n\u2003"})
    @DisplayName("AC-001-05, AC-001-12: a missing name, or one of only whitespace of any kind, is rejected")
    void rejectsBlankName(String name) {
        assertThat(errorsForName(name)).containsExactly(NAME_REQUIRED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u200B", "\uFEFF\u2060", "\u200D \u200E", "\u00AD"})
    @DisplayName("AC-001-05, AC-001-12: a name of only invisible characters is rejected")
    void rejectsInvisibleName(String name) {
        assertThat(errorsForName(name)).containsExactly(NAME_REQUIRED);
    }

    // Emoji can be built with invisible characters: a flag that ends in tag characters, and a joined pair.
    @ParameterizedTest
    @ValueSource(strings = {
        "Team \uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC7F", "\uD83D\uDC68\u200D\uD83D\uDC69 home"
    })
    @DisplayName("AC-001-06: invisible characters that are part of an emoji are kept")
    void keepsInvisibleCharactersInEmoji(String name) {
        assertThat(new ProjectRequest(name, null).name()).isEqualTo(name);
        assertThat(errorsForName(name)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    @DisplayName("AC-001-06: names of 1 and 100 characters are accepted")
    void acceptsNameAtLimits(int length) {
        assertThat(errorsForName("a".repeat(length))).isEmpty();
    }

    @Test
    @DisplayName("AC-001-07, AC-001-12: a name of 101 characters is rejected")
    void rejectsLongName() {
        assertThat(errorsForName("a".repeat(101))).containsExactly(NAME_TOO_LONG);
    }

    @Test
    @DisplayName("AC-001-06: a name of 100 emoji is accepted, because each counts as one character")
    void acceptsNameOf100Emoji() {
        assertThat(errorsForName(EMOJI.repeat(100))).isEmpty();
    }

    @Test
    @DisplayName("AC-001-07: a name of 101 emoji is rejected")
    void rejectsNameOf101Emoji() {
        assertThat(errorsForName(EMOJI.repeat(101))).containsExactly(NAME_TOO_LONG);
    }

    @ParameterizedTest
    @ValueSource(strings = {" My  site ", "\u00A0My  site\u00A0", "\tMy  site\t", "\r\n\u2003My  site \u00A0\t\n", "\u200BMy  site\uFEFF\u2060"})
    @DisplayName("AC-001-08: whitespace of any kind around a name is removed, and whitespace inside it is kept")
    void trimsName(String name) {
        assertThat(new ProjectRequest(name, null).name()).isEqualTo("My  site");
    }

    @Test
    @DisplayName("AC-001-08: the name is trimmed before its length is checked")
    void trimsNameBeforeCheckingLength() {
        assertThat(errorsForName(" " + "a".repeat(100) + " ")).isEmpty();
    }

    @Test
    @DisplayName("AC-001-09, AC-001-27: a description of 1,000 characters is accepted")
    void acceptsDescriptionAtLimit() {
        assertThat(errorsForDescription("a".repeat(1000))).isEmpty();
        assertThat(errorsForDescription(EMOJI.repeat(1000))).isEmpty();
    }

    @Test
    @DisplayName("AC-001-09, AC-001-27: a description of 1,001 characters is rejected")
    void rejectsLongDescription() {
        assertThat(errorsForDescription("a".repeat(1001))).containsExactly(DESCRIPTION_TOO_LONG);
        assertThat(errorsForDescription(EMOJI.repeat(1001))).containsExactly(DESCRIPTION_TOO_LONG);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\u00A0\t\r\n", "\u200B\uFEFF"})
    @DisplayName("AC-001-04, AC-001-26: a missing or blank description becomes null and is accepted")
    void turnsBlankDescriptionIntoNull(String description) {
        assertThat(new ProjectRequest("Website", description).description()).isNull();
        assertThat(errorsForDescription(description)).isEmpty();
    }

    @Test
    @DisplayName("FR-013: any other description is kept as typed, with its line breaks")
    void keepsDescriptionAsTyped() {
        String description = "  First line\n\n  second line\n";

        assertThat(new ProjectRequest("Website", description).description()).isEqualTo(description);
    }

    @Test
    @DisplayName("T011: NUL characters are rejected, because PostgreSQL cannot store them")
    void rejectsNulCharacters() {
        assertThat(errorsForName("Web\0site")).containsExactly("name: Contains an unsupported character");
        assertThat(errorsForDescription("First line\nsecond\0line"))
                .containsExactly("description: Contains an unsupported character");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\uD83D", "\uDE00", "a\uD83Db", "\uDE00\uD83D"})
    @DisplayName("T011: half of an emoji is rejected, because PostgreSQL would store it as a question mark")
    void rejectsUnpairedSurrogates(String text) {
        assertThat(errorsForName(text)).containsExactly("name: Contains an unsupported character");
        assertThat(errorsForDescription(text)).containsExactly("description: Contains an unsupported character");
    }

    private static List<String> errorsForName(String name) {
        return errors(new ProjectRequest(name, null));
    }

    private static List<String> errorsForDescription(String description) {
        return errors(new ProjectRequest("Website", description));
    }

    private static List<String> errors(ProjectRequest request) {
        return validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .toList();
    }
}

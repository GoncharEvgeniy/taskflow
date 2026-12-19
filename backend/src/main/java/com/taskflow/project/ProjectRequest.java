package com.taskflow.project;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;

/** The body of a create or update. Values are cleaned on creation, so validation sees what would be saved. */
public record ProjectRequest(
        @NotEmpty(message = "Name is required")
        @CodePointLength(max = 100, message = "Name must be at most 100 characters")
        @Pattern(regexp = NO_NUL, message = UNSUPPORTED_CHARACTER)
        String name,

        @CodePointLength(max = 1000, message = "Description must be at most 1,000 characters")
        @Pattern(regexp = NO_NUL, message = UNSUPPORTED_CHARACTER)
        String description) {

    // PostgreSQL cannot store the NUL character.
    private static final String NO_NUL = "[^\\x00]*";
    private static final String UNSUPPORTED_CHARACTER = "Contains an unsupported character";

    // The frontend uses the same set. strip() and trim() would keep non-breaking spaces.
    private static final String WHITESPACE = "[\\t-\\r\\p{Z}]";

    public ProjectRequest {
        name = name == null ? null : trim(name);
        description = description == null || trim(description).isEmpty() ? null : description;
    }

    private static String trim(String text) {
        // The lookbehind tries each run of whitespace only once, so a very long run inside the text stays fast.
        return text.replaceAll("^" + WHITESPACE + "+|(?<!" + WHITESPACE + ")" + WHITESPACE + "+\\z", "");
    }
}

package com.taskflow.project;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;

/** The body of a create or update. Values are cleaned on creation, so validation sees what would be saved. */
public record ProjectRequest(
        // springdoc does not read @CodePointLength, so @Schema repeats the limits.
        @Schema(maxLength = 100, description = "Trimmed before it is checked. Unique per user, ignoring case.")
        @NotEmpty(message = "Name is required")
        @CodePointLength(max = 100, message = "Name must be at most 100 characters")
        @Pattern(regexp = STORABLE, message = UNSUPPORTED_CHARACTER)
        String name,

        @Schema(
                types = {"string", "null"},
                maxLength = 1000,
                description = "Plain text; line breaks are kept.")
        @CodePointLength(max = 1000, message = "Description must be at most 1,000 characters")
        @Pattern(regexp = STORABLE, message = UNSUPPORTED_CHARACTER)
        String description) {

    // PostgreSQL cannot store the NUL character, and its driver turns half of an emoji (a lone surrogate) into "?".
    private static final String STORABLE = "[^\\x00\\p{Cs}]*";
    private static final String UNSUPPORTED_CHARACTER = "Contains an unsupported character";

    // The frontend uses the same sets. strip() and trim() would keep non-breaking spaces. The zero-width space, word
    // joiner and byte order mark count as whitespace, because at either end of a text they show nothing.
    private static final String WHITESPACE = "[\\t-\\r\\p{Z}\\u200B\\u2060\\uFEFF]";
    // A name of only these would look empty. Inside other text they stay, because emoji and some scripts need them.
    private static final String INVISIBLE_ONLY = "[\\t-\\r\\p{Z}\\p{Cf}]*";

    public ProjectRequest {
        name = name == null ? null : cleanName(name);
        description = description == null || trim(description).isEmpty() ? null : description;
    }

    private static String cleanName(String name) {
        String trimmed = trim(name);
        return trimmed.matches(INVISIBLE_ONLY) ? "" : trimmed;
    }

    private static String trim(String text) {
        // The lookbehind tries each run of whitespace only once, so a very long run inside the text stays fast.
        return text.replaceAll("^" + WHITESPACE + "+|(?<!" + WHITESPACE + ")" + WHITESPACE + "+\\z", "");
    }
}

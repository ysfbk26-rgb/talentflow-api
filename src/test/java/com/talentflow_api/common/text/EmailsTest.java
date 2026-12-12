package com.talentflow_api.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailsTest {

    @Test
    void normalizesTrimmedLowerCaseAndTreatsBlankAsAbsent() {
        assertThat(Emails.normalize(null)).isEmpty();
        assertThat(Emails.normalize("   ")).isEmpty();
        assertThat(Emails.normalize("  Ada@Example.COM ")).contains("ada@example.com");
        assertThat(Emails.normalizeOrNull("  Ada@Example.COM ")).isEqualTo("ada@example.com");
        assertThat(Emails.normalizeOrNull(" \t ")).isNull();
    }
}

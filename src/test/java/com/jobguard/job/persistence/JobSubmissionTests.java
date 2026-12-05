package com.jobguard.job.persistence;

import java.time.Duration;
import java.time.Instant;

import com.jobguard.job.RetryPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class JobSubmissionTests {

    private final RetryPolicy policy = new RetryPolicy(3, Duration.ofNanos(1), 2, Duration.ofDays(90));

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "1job", "job type", "job;DROP TABLE jobs"})
    void rejectsInvalidTypes(String type) {
        assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission(type, "{}", policy, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", " leading", "trailing ", "\tkey", "key\n", "key\0"})
    void rejectsInvalidKeys(String key) {
        assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission("email", "{}", policy, null, key));
    }

    @Test
    void rejectsNullRequiredInputsAndOverlongIdentifiers() {
        assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission(null, "{}", policy, null, null));
        assertThatNullPointerException().isThrownBy(() -> new JobSubmission("email", null, policy, null, null));
        assertThatNullPointerException().isThrownBy(() -> new JobSubmission("email", "{}", null, null, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission("a".repeat(101), "{}", policy, null, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission("email", "{}", policy, null, "a".repeat(201)));
    }

    @Test
    void inputByteLimitAccountsForUtf8AndDoesNotExposePayload() {
        String payload = "{\"text\":\"" + "é".repeat(40_000) + "\"}";
        assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission("email", payload, policy, null, null));
        assertThat(new JobSubmission("email", "{\"private\":true}", policy, null, "private-key").toString())
                .doesNotContain("private", "true");
    }

    @Test
    void persistedPolicyRejectsDomainDelayBeyondNinetyDaysBeforeNanosecondConversion() {
        var enormous = new RetryPolicy(3, Duration.ofNanos(1), 2, Duration.ofSeconds(Long.MAX_VALUE));
        assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission("email", "{}", enormous, null, null));
        assertThat(new JobSubmission("email", "{}", policy, null, null).retryPolicy()).isEqualTo(policy);
    }

    @Test
    void roundsScheduleUpWithoutMovingAnExactMicrosecond() {
        var base = Instant.parse("2026-12-04T00:00:00Z");
        assertThat(new JobSubmission("email", "{}", policy, base.plusNanos(1), null).scheduledAt())
                .isEqualTo(base.plusNanos(1_000));
        assertThat(new JobSubmission("email", "{}", policy, base.plusNanos(1_000), null).scheduledAt())
                .isEqualTo(base.plusNanos(1_000));
        assertThat(new JobSubmission("email", "{}", policy, base.plusNanos(999_999_999), null).scheduledAt())
                .isEqualTo(base.plusSeconds(1));
    }

    @Test
    void enforcesTimestampBoundsAfterRounding() {
        assertThat(new JobSubmission("email", "{}", policy, JobSubmission.MIN_TIME, null).scheduledAt())
                .isEqualTo(JobSubmission.MIN_TIME);
        for (var time : new Instant[] {JobSubmission.MIN_TIME.minusNanos(1), JobSubmission.MAX_TIME,
                JobSubmission.MAX_TIME.minusNanos(1), Instant.MAX}) {
            assertThatIllegalArgumentException().isThrownBy(() -> new JobSubmission("email", "{}", policy, time, null));
        }
    }

    @Test
    void keysUseUnicodeCharacterCountAndOptionalFieldsRemainOptional() {
        String key = "😀".repeat(200);
        assertThat(new JobSubmission("email", "{}", policy, null, key).idempotencyKey()).isEqualTo(key);
        var optional = new JobSubmission("email", "{}", policy, null, null);
        assertThat(optional.scheduledAt()).isNull();
        assertThat(optional.idempotencyKey()).isNull();
    }
}

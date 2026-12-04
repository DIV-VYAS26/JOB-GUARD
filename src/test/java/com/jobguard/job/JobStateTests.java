package com.jobguard.job;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class JobStateTests {

    @ParameterizedTest
    @CsvSource({
            "PENDING, PROCESSING",
            "PROCESSING, COMPLETED",
            "PROCESSING, RETRY_WAIT",
            "PROCESSING, DEAD",
            "RETRY_WAIT, PROCESSING"
    })
    void permitsBaselineTransitions(JobState from, JobState to) {
        assertThat(from.canTransitionTo(to)).isTrue();
        assertThat(from.transitionTo(to)).isEqualTo(to);
    }

    @ParameterizedTest
    @CsvSource({
            "PENDING, PENDING", "PENDING, RETRY_WAIT", "PENDING, COMPLETED", "PENDING, DEAD",
            "PROCESSING, PENDING", "PROCESSING, PROCESSING",
            "RETRY_WAIT, PENDING", "RETRY_WAIT, RETRY_WAIT",
            "RETRY_WAIT, COMPLETED", "RETRY_WAIT, DEAD",
            "COMPLETED, PENDING", "COMPLETED, PROCESSING", "COMPLETED, RETRY_WAIT",
            "COMPLETED, COMPLETED", "COMPLETED, DEAD",
            "DEAD, PENDING", "DEAD, PROCESSING", "DEAD, RETRY_WAIT",
            "DEAD, COMPLETED", "DEAD, DEAD"
    })
    void rejectsAllOtherTransitionsIncludingTerminalAndSelfTransitions(JobState from, JobState to) {
        assertThat(from.canTransitionTo(to)).isFalse();
        assertThatIllegalStateException().isThrownBy(() -> from.transitionTo(to));
    }

    @ParameterizedTest
    @CsvSource({"PENDING, false", "PROCESSING, false", "RETRY_WAIT, false",
            "COMPLETED, true", "DEAD, true"})
    void identifiesTerminalStates(JobState state, boolean terminal) {
        assertThat(state.isTerminal()).isEqualTo(terminal);
    }

    @Test
    void rejectsNullTargets() {
        for (var state : JobState.values()) {
            assertThatNullPointerException().isThrownBy(() -> state.canTransitionTo(null));
            assertThatNullPointerException().isThrownBy(() -> state.transitionTo(null));
        }
    }
}

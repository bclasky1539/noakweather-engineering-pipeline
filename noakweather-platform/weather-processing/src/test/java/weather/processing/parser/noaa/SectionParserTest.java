/*
 * NoakWeather Engineering Pipeline(TM) is a multi-source weather data engineering platform
 * Copyright (C) 2025-2026 bclasky1539
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package weather.processing.parser.noaa;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import weather.exception.InvalidObservationException;
import weather.processing.parser.common.ParseIssue;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static weather.processing.parser.noaa.SectionPolicy.RejectedText.CONSUME;
import static weather.processing.parser.noaa.SectionPolicy.RejectedText.KEEP;
import static weather.processing.parser.noaa.SectionPolicy.RejectedText.MOVE_TO_UNPARSED;
import static weather.processing.parser.noaa.SectionPolicy.Scheduling.FIRST_MATCH_RESTART;
import static weather.processing.parser.noaa.SectionPolicy.Scheduling.PASSES;
import static weather.processing.parser.noaa.SectionPolicy.UnrecognizedToken.SKIP_TO_UNPARSED;
import static weather.processing.parser.noaa.SectionPolicy.UnrecognizedToken.STOP;

/**
 * Tests for {@link SectionParser}, the shared group parsing engine (#153, #154).
 * <p>
 * Handlers record "name:group" into a list target, so each test can see which
 * handler parsed what, in which order.
 */
class SectionParserTest {

    private static final String SECTION = "test section";

    private static GroupHandler<List<String>> recording(String name, String regex) {
        return PatternGroupHandler.single(name, Pattern.compile(regex),
                (target, matcher) -> target.add(name + ":" + matcher.group(0).trim()));
    }

    private static GroupHandler<List<String>> rejecting(String name) {
        return PatternGroupHandler.single(name, Pattern.compile("^x9\\s*"), (target, matcher) -> {
            throw new InvalidObservationException("Test.field", matcher.group(0).trim(), "Invalid test group");
        });
    }

    private static SectionResult run(List<GroupHandler<List<String>>> handlers, SectionPolicy policy,
                                     String text, List<String> target) {
        return new SectionParser<>(SECTION, handlers, policy).parse(text, target);
    }

    // ==================== Scheduling ====================

    @Test
    void testFirstMatchRestart_RestartsFromFirstHandlerAfterProgress() {
        // After B takes "b", A (first in the list) gets "a" before C
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(recording("A", "^a\\s*"), recording("B", "^b\\s*"), recording("C", "^a\\s*")),
                SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP), "b a", target);

        assertThat(target).containsExactly("B:b", "A:a");
        assertThat(result.remaining()).isEmpty();
    }

    @Test
    void testPasses_RunsEveryHandlerOncePerPass() {
        // After B takes "b", the pass continues with C, which gets "a" before A
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(recording("A", "^a\\s*"), recording("B", "^b\\s*"), recording("C", "^a\\s*")),
                SectionPolicy.of(PASSES, CONSUME, STOP), "b a", target);

        assertThat(target).containsExactly("B:b", "C:a");
        assertThat(result.remaining()).isEmpty();
    }

    @Test
    void testPasses_LaterPassPicksUpGroupExposedByAnotherHandler() {
        // An only matches once B has consumed the token in front of it
        List<String> target = new ArrayList<>();
        run(List.of(recording("A", "^a\\s*"), recording("B", "^b\\s*")),
                SectionPolicy.of(PASSES, KEEP, STOP), "b a", target);

        assertThat(target).containsExactly("B:b", "A:a");
    }

    // ==================== Rejected text ====================

    @Test
    void testRejected_Consume_DropsGroupAndContinues() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("B", "^b\\s*")),
                SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP), "x9 b", target);

        assertThat(target).containsExactly("B:b");
        assertThat(result.remaining()).isEmpty();
        assertThat(result.rejections()).singleElement().satisfies(rejection -> {
            assertThat(rejection.handlerName()).isEqualTo("R");
            assertThat(rejection.matchedText()).isEqualTo("x9");
            assertThat(rejection.reason()).isInstanceOf(InvalidObservationException.class);
        });
    }

    @Test
    void testRejected_KeepAndStop_LeavesGroupInRemaining() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("B", "^b\\s*")),
                SectionPolicy.of(FIRST_MATCH_RESTART, KEEP, STOP), "x9 b", target);

        assertThat(target).isEmpty();
        assertThat(result.remaining()).isEqualTo("x9 b");
        assertThat(result.rejections()).hasSize(1);
    }

    @Test
    void testRejected_KeepAndSkip_MovesGroupToUnparsedAndContinues() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("B", "^b\\s*")),
                SectionPolicy.of(PASSES, KEEP, SKIP_TO_UNPARSED), "x9 b", target);

        assertThat(target).containsExactly("B:b");
        assertThat(result.unparsedTokens()).containsExactly("x9");
        assertThat(result.rejections()).hasSize(1);
    }

    @Test
    void testRejected_Keep_RecordedOnceWhileGroupStaysAtFront() {
        // Q is not anchored, so it makes progress behind the kept x9 and forces a
        // second pass in which R rejects x9 again
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("Q", "q\\s*")),
                SectionPolicy.of(PASSES, KEEP, STOP), "x9 q", target);

        assertThat(target).containsExactly("Q:q");
        assertThat(result.rejections()).hasSize(1);
        assertThat(result.remaining()).isEqualTo("x9 ");
    }

    @Test
    void testRejected_Keep_SameTextAgainAfterSkipIsRecordedAgain() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("B", "^b\\s*")),
                SectionPolicy.of(PASSES, KEEP, SKIP_TO_UNPARSED), "x9 b x9", target);

        assertThat(result.unparsedTokens()).containsExactly("x9", "x9");
        assertThat(result.rejections()).hasSize(2);
    }

    @Test
    void testRejected_Consume_EachOccurrenceRecorded() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("B", "^b\\s*")),
                SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP), "x9 b x9", target);

        assertThat(target).containsExactly("B:b");
        assertThat(result.rejections()).hasSize(2);
    }

    @Test
    void testRejected_LoggedAtDebugOnRejectedCategory() {
        try (LogCapture rejected = LogCapture.of(RejectedGroupLog.CATEGORY, Level.DEBUG)) {
            run(List.of(rejecting("test group")),
                    SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP), "x9", new ArrayList<>());

            assertThat(rejected.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("Rejected test group 'x9' [Test.field]: Invalid test group: x9");
            });
        }
    }

    @Test
    void testRejected_MoveToUnparsed_KeepsGroupAndContinues() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("B", "^b\\s*")),
                SectionPolicy.of(FIRST_MATCH_RESTART, MOVE_TO_UNPARSED, STOP), "x9 b", target);

        // Unlike KEEP with STOP, the rejected group does not block what follows
        assertThat(target).containsExactly("B:b");
        assertThat(result.unparsedTokens()).containsExactly("x9");
        assertThat(result.remaining()).isEmpty();
        assertThat(result.rejections()).singleElement()
                .satisfies(rejection -> assertThat(rejection.matchedText()).isEqualTo("x9"));
    }

    @Test
    void testRejected_MoveToUnparsed_EachOccurrenceMovedInReportOrder() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(rejecting("R"), recording("B", "^b\\s*")),
                SectionPolicy.of(FIRST_MATCH_RESTART, MOVE_TO_UNPARSED, STOP), "x9 b x9 zz b", target);

        // Both x9 groups are moved aside; parsing stops at the unrecognized zz
        assertThat(target).containsExactly("B:b");
        assertThat(result.unparsedTokens()).containsExactly("x9", "x9");
        // The rest keeps the legacy trailing space from the last removed match
        assertThat(result.remaining()).isEqualTo("zz b ");
        assertThat(result.rejections()).hasSize(2);
        assertThat(result.unparsedAndRemainingText()).isEqualTo("x9 x9 zz b");
    }

    @Test
    void testFailed_MoveToUnparsed_LoggedAtErrorAndGroupKept() {
        IllegalStateException bug = new IllegalStateException("boom");
        List<String> target = new ArrayList<>();

        try (LogCapture errors = LogCapture.of(SectionParser.class)) {
            SectionResult result = run(List.of(failing(bug), recording("B", "^b\\s*")),
                    SectionPolicy.of(FIRST_MATCH_RESTART, MOVE_TO_UNPARSED, STOP), "f b", target);

            // A bug does not drop data either: the group is kept and parsing continues
            assertThat(target).containsExactly("B:b");
            assertThat(result.unparsedTokens()).containsExactly("f");
            assertThat(result.trippedHandlers()).isEmpty();
            assertThat(errors.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getThrown()).isSameAs(bug);
            });
            assertThat(result.failures()).singleElement()
                    .satisfies(failure -> assertThat(failure.matchedText()).isEqualTo("f"));
        }
    }

    // ==================== Unrecognized tokens ====================

    @Test
    void testUnrecognized_Stop_ReturnsRestAsRemaining() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(recording("B", "^b\\s*")),
                SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP), "zz b", target);

        assertThat(target).isEmpty();
        assertThat(result.remaining()).isEqualTo("zz b");
        assertThat(result.unparsedTokens()).isEmpty();
        assertThat(result.unparsedText()).isNull();
    }

    @Test
    void testUnrecognized_Skip_CollectsTokensAndParsesWhatFollows() {
        List<String> target = new ArrayList<>();
        SectionResult result = run(List.of(recording("B", "^b\\s*")),
                SectionPolicy.of(PASSES, KEEP, SKIP_TO_UNPARSED), "zz b yy", target);

        assertThat(target).containsExactly("B:b");
        assertThat(result.remaining()).isEmpty();
        assertThat(result.unparsedTokens()).containsExactly("zz", "yy");
        assertThat(result.unparsedText()).isEqualTo("zz yy");
    }

    @ParameterizedTest
    @EnumSource(SectionPolicy.Scheduling.class)
    void testEmptyAndBlankText_ParseNothing(SectionPolicy.Scheduling scheduling) {
        List<String> target = new ArrayList<>();
        SectionParser<List<String>> parser = new SectionParser<>(SECTION, List.of(recording("A", "^a\\s*")),
                SectionPolicy.of(scheduling, KEEP, SKIP_TO_UNPARSED));

        assertThat(parser.parse("", target).remaining()).isEmpty();
        assertThat(parser.parse("   ", target).remaining()).isEqualTo("   ");
        assertThat(target).isEmpty();
    }

    // ==================== Boundary ====================

    @ParameterizedTest
    @EnumSource(SectionPolicy.Scheduling.class)
    void testBoundary_StopsBeforeNextSection(SectionPolicy.Scheduling scheduling) {
        List<String> target = new ArrayList<>();
        SectionPolicy policy = SectionPolicy.of(scheduling, CONSUME, SKIP_TO_UNPARSED)
                .withBoundary(text -> text.startsWith("FM"));

        SectionResult result = run(List.of(recording("A", "^a\\s*"), recording("B", "^b\\s*")),
                policy, "a FM12 b", target);

        assertThat(target).containsExactly("A:a");
        assertThat(result.remaining()).isEqualTo("FM12 b ");
        assertThat(result.unparsedTokens()).isEmpty();
    }

    // ==================== Failed groups ====================

    /**
     * A handler that matches the group "f" and always throws {@code bug}.
     */
    private static GroupHandler<List<String>> failing(RuntimeException bug) {
        return PatternGroupHandler.single("F", Pattern.compile("^f\\s*"), (target, matcher) -> {
            throw bug;
        });
    }

    @Test
    void testFailed_Consume_LoggedAtErrorAndHandlerStaysEnabled() {
        IllegalStateException bug = new IllegalStateException("boom");
        List<String> target = new ArrayList<>();

        try (LogCapture errors = LogCapture.of(SectionParser.class)) {
            SectionResult result = run(List.of(failing(bug), recording("B", "^b\\s*")),
                    SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP), "f b f", target);

            // Both f groups were handled (no breaker), and b in between was parsed
            assertThat(target).containsExactly("B:b");
            assertThat(result.remaining()).isEmpty();
            assertThat(result.trippedHandlers()).isEmpty();
            assertThat(result.rejections()).isEmpty();
            // Each failure is logged at ERROR...
            assertThat(errors.events()).hasSize(2).allSatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("Unexpected error in handler 'F' on 'f'");
                assertThat(event.getThrown()).isSameAs(bug);
            });
            // ...and recorded in the result (#139)
            assertThat(result.failures()).hasSize(2).allSatisfy(failure -> {
                assertThat(failure.handlerName()).isEqualTo("F");
                assertThat(failure.matchedText()).isEqualTo("f");
                assertThat(failure.cause()).isSameAs(bug);
            });
        }
    }

    @Test
    void testFailed_Keep_LoggedOnceWhileGroupStaysAtFront() {
        List<String> target = new ArrayList<>();

        try (LogCapture errors = LogCapture.of(SectionParser.class)) {
            SectionResult result = run(List.of(failing(new IllegalStateException("boom")), recording("Q", "q\\s*")),
                    SectionPolicy.of(PASSES, KEEP, SKIP_TO_UNPARSED), "f q", target);

            assertThat(target).containsExactly("Q:q");
            assertThat(result.unparsedTokens()).containsExactly("f");
            assertThat(errors.events()).hasSize(1);
            assertThat(result.failures()).hasSize(1);
        }
    }

    // ==================== Circuit breaker ====================

    @Test
    void testBreaker_TripsFailingHandlerAndKeepsOthersRunning() {
        GroupHandler<List<String>> failing = new GroupHandler<>("failing", (text, target) -> {
            throw new IllegalStateException("boom");
        });
        // Repeating, so B can parse both groups after the breaker trips (a single handler parses once)
        GroupHandler<List<String>> repeatingB = PatternGroupHandler.repeating("B", Pattern.compile("^b\\s*"),
                (t, m) -> t.add("B:" + m.group(0).trim()));
        List<String> target = new ArrayList<>();

        try (LogCapture warnings = LogCapture.of(SectionParser.class)) {
            SectionResult result = run(List.of(failing, repeatingB),
                    SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP), "b b", target);

            assertThat(target).containsExactly("B:b", "B:b");
            assertThat(result.trippedHandlers()).containsExactly("failing");
            assertThat(warnings.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("Group handler 'failing' in test section failed on 'b b' "
                                + "and is disabled for the rest of this section");
                assertThat(event.getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("boom");
            });
        }
    }

    @Test
    void testBreaker_PlainIllegalArgumentExceptionFromStepTripsHandler() {
        // A plain IAE escaping a step is a programming error, not rejected data (#133)
        GroupHandler<List<String>> buggy = new GroupHandler<>("buggy", (text, target) -> {
            throw new IllegalArgumentException("bug");
        });

        try (LogCapture warnings = LogCapture.of(SectionParser.class)) {
            SectionResult result = run(List.of(buggy, recording("B", "^b\\s*")),
                    SectionPolicy.of(PASSES, KEEP, STOP), "b", new ArrayList<>());

            assertThat(result.trippedHandlers()).containsExactly("buggy");
            assertThat(result.rejections()).isEmpty();
            assertThat(warnings.events()).singleElement()
                    .satisfies(event -> assertThat(event.getThrown()).hasMessage("bug"));
        }
    }

    @Test
    void testBreaker_NullOutcomeTripsHandler() {
        GroupHandler<List<String>> nullOutcome = new GroupHandler<>("null outcome", (text, target) -> null);

        try (LogCapture warnings = LogCapture.of(SectionParser.class)) {
            SectionResult result = run(List.of(nullOutcome, recording("B", "^b\\s*")),
                    SectionPolicy.of(PASSES, KEEP, STOP), "b", new ArrayList<>());

            assertThat(result.trippedHandlers()).containsExactly("null outcome");
            assertThat(warnings.events()).singleElement()
                    .satisfies(event -> assertThat(event.getThrown()).hasMessage("Group handler returned null"));
        }
    }

    @Test
    void testBreaker_ResetsOnEveryParseCall() {
        int[] calls = {0};
        GroupHandler<List<String>> failsOnce = new GroupHandler<>("fails once", (text, target) -> {
            if (calls[0]++ == 0) {
                throw new IllegalStateException("first call fails");
            }
            return GroupOutcome.noMatch();
        });
        SectionParser<List<String>> parser = new SectionParser<>(SECTION, List.of(failsOnce),
                SectionPolicy.of(FIRST_MATCH_RESTART, CONSUME, STOP));

        try (LogCapture warnings = LogCapture.of(SectionParser.class)) {
            assertThat(parser.parse("a", new ArrayList<>()).trippedHandlers()).containsExactly("fails once");
            assertThat(parser.parse("a", new ArrayList<>()).trippedHandlers()).isEmpty();
            assertThat(warnings.events()).hasSize(1);
        }
    }

    // ==================== Construction ====================

    @Test
    @SuppressWarnings("DataFlowIssue")
        // invalid arguments on purpose: each call must throw
    void testConstructor_RejectsInvalidArguments() {
        List<GroupHandler<List<String>>> handlers = List.of(recording("A", "^a"));
        SectionPolicy policy = SectionPolicy.of(PASSES, KEEP, STOP);
        List<GroupHandler<List<String>>> withNull = new ArrayList<>();
        withNull.add(null);
        List<GroupHandler<List<String>>> duplicates = List.of(recording("A", "^a"), recording("A", "^b"));

        assertThatThrownBy(() -> new SectionParser<>(null, handlers, policy))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Section name cannot be null or blank");
        assertThatThrownBy(() -> new SectionParser<>(" ", handlers, policy))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Section name cannot be null or blank");
        assertThatThrownBy(() -> new SectionParser<List<String>>(SECTION, null, policy))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Section handlers cannot be null");
        assertThatThrownBy(() -> new SectionParser<>(SECTION, handlers, null))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Section policy cannot be null");
        assertThatThrownBy(() -> new SectionParser<>(SECTION, withNull, policy))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Section handlers cannot contain null");
        assertThatThrownBy(() -> new SectionParser<>(SECTION, duplicates, policy))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Duplicate group handler name: A");
    }

    @Test
    @SuppressWarnings("DataFlowIssue")
        // null text on purpose: parse must throw
    void testParse_RejectsNullText() {
        SectionParser<List<String>> parser = new SectionParser<>(SECTION, List.of(),
                SectionPolicy.of(PASSES, KEEP, STOP));
        List<String> target = new ArrayList<>();

        assertThatThrownBy(() -> parser.parse(null, target))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessage("Section text cannot be null");
    }

    // ==================== Section result ====================

    @Test
    void testUnparsedAndRemainingText_NullWhenEverythingParsed() {
        SectionResult result = new SectionResult("", List.of(), List.of(), List.of(), java.util.Set.of());

        assertThat(result.unparsedAndRemainingText()).isNull();
    }

    @Test
    void testUnparsedAndRemainingText_RemainingOnly() {
        SectionResult result = new SectionResult("zz b ", List.of(), List.of(), List.of(), java.util.Set.of());

        assertThat(result.unparsedAndRemainingText()).isEqualTo("zz b");
    }

    @Test
    void testUnparsedAndRemainingText_TokensOnly() {
        SectionResult result = new SectionResult("", List.of("x9", "yy"), List.of(), List.of(), java.util.Set.of());

        assertThat(result.unparsedAndRemainingText()).isEqualTo("x9 yy");
    }

    @Test
    void testToParseIssues_RejectionsThenFailuresThenDisabledHandlers() {
        InvalidObservationException rejection =
                new InvalidObservationException("Test.field", "x9", "Invalid test group");
        IllegalStateException bug = new IllegalStateException("boom");
        SectionResult result = new SectionResult("", List.of(),
                List.of(new SectionResult.Rejection("R", "x9", rejection)),
                List.of(new SectionResult.Failure("F", "f", bug)),
                java.util.Set.of("Z", "A"));

        assertThat(result.toParseIssues(SECTION)).containsExactly(
                ParseIssue.rejected(SECTION, "R", "x9", rejection),
                ParseIssue.failed(SECTION, "F", "f", bug),
                ParseIssue.handlerDisabled(SECTION, "A"),
                ParseIssue.handlerDisabled(SECTION, "Z"));
    }

    @Test
    void testToParseIssues_EmptyWhenTheRunHadNone() {
        SectionResult result = new SectionResult("", List.of(), List.of(), List.of(), java.util.Set.of());

        assertThat(result.toParseIssues(SECTION)).isEmpty();
    }

    // ==================== Parse once/again result ====================

    @Test
    @DisplayName("A single handler parses once; a second matching token is left unparsed (#270)")
    void singleHandlerParsesOnce() {
        Pattern wordA = Pattern.compile("^A(?=\\s|$)");
        SectionPolicy policy = SectionPolicy.of(SectionPolicy.Scheduling.FIRST_MATCH_RESTART,
                SectionPolicy.RejectedText.MOVE_TO_UNPARSED, SectionPolicy.UnrecognizedToken.SKIP_TO_UNPARSED);
        List<String> target = new ArrayList<>();
        SectionParser<List<String>> parser = new SectionParser<>("test",
                List.of(PatternGroupHandler.single("a", wordA, (t, m) -> t.add(m.group()))), policy);

        SectionResult result = parser.parse("A A", target);

        assertThat(target).containsExactly("A");
        assertThat(result.unparsedTokens()).containsExactly("A");
    }

    @Test
    @DisplayName("A repeating handler parses every matching token (#270)")
    void repeatingHandlerParsesAgain() {
        Pattern wordA = Pattern.compile("^A(?=\\s|$)");
        SectionPolicy policy = SectionPolicy.of(SectionPolicy.Scheduling.FIRST_MATCH_RESTART,
                SectionPolicy.RejectedText.MOVE_TO_UNPARSED, SectionPolicy.UnrecognizedToken.SKIP_TO_UNPARSED);
        List<String> target = new ArrayList<>();
        SectionParser<List<String>> parser = new SectionParser<>("test",
                List.of(PatternGroupHandler.repeating("a", wordA, (t, m) -> t.add(m.group()))), policy);

        parser.parse("A A", target);

        assertThat(target).containsExactly("A", "A");
    }

    @Test
    @DisplayName("A rejected group does not retire a single handler (#270)")
    void rejectedGroupDoesNotRetireSingleHandler() {
        Pattern wordAOrX = Pattern.compile("^[AX](?=\\s|$)");
        SectionPolicy policy = SectionPolicy.of(SectionPolicy.Scheduling.FIRST_MATCH_RESTART,
                SectionPolicy.RejectedText.MOVE_TO_UNPARSED, SectionPolicy.UnrecognizedToken.SKIP_TO_UNPARSED);
        List<String> target = new ArrayList<>();
        SectionParser<List<String>> parser = new SectionParser<>("test",
                List.of(PatternGroupHandler.single("a", wordAOrX, (t, m) -> {
                    if ("X".equals(m.group())) {
                        throw new InvalidObservationException("Test.value", "X", "rejected");
                    }
                    t.add(m.group());
                })), policy);

        SectionResult result = parser.parse("X A", target);

        assertThat(target).containsExactly("A");
        assertThat(result.unparsedTokens()).containsExactly("X");
    }
}

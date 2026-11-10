package eu.openaire.observatory.indicator.result;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Something that could not be collected for one period, e.g. because the survey question behind it was
 * paused that year. {@code period} is written like the {@code period} dimension of a data point (the
 * year as a string). {@code dimension} and {@code member} name the dimension member that could not be
 * collected; both are null when nothing could be collected for the period.
 *
 * <p>{@code effect} says how the result reflects it:
 * <ul>
 *   <li>{@link #OMITTED}: the affected points are not in {@code data}. When {@code dimension} is one the
 *       result is grouped by, only that member's points are missing. Otherwise (the dimension was pinned
 *       by a filter, or no dimension is named) every point of the period is missing.</li>
 *   <li>{@link #PARTIAL}: the period's points are present, but their values were computed without
 *       {@code member}, e.g. a total over 10 of 12 areas.</li>
 * </ul>
 */
public record IndicatorExclusion(
    String period,
    @JsonInclude(JsonInclude.Include.NON_NULL) String dimension,
    @JsonInclude(JsonInclude.Include.NON_NULL) String member,
    String reason,
    String effect
) {
    /** The survey question behind the value is paused in that period's survey. */
    public static final String QUESTION_PAUSED = "QUESTION_PAUSED";

    /** The affected points are left out of {@code data}. */
    public static final String OMITTED = "OMITTED";

    /** The affected points are in {@code data}, computed without the excluded member. */
    public static final String PARTIAL = "PARTIAL";

    public static IndicatorExclusion questionPaused(int period, String dimension, String member) {
        return new IndicatorExclusion(String.valueOf(period), dimension, member, QUESTION_PAUSED, OMITTED);
    }

    public static IndicatorExclusion questionPaused(int period) {
        return new IndicatorExclusion(String.valueOf(period), null, null, QUESTION_PAUSED, OMITTED);
    }

    public static IndicatorExclusion questionPausedPartial(int period, String dimension, String member) {
        return new IndicatorExclusion(String.valueOf(period), dimension, member, QUESTION_PAUSED, PARTIAL);
    }

    /** Whether this exclusion accounts for a missing point of the group identified by {@code groupKey} in {@code period}. */
    public boolean appliesTo(Map<String, Object> groupKey, String period) {
        if (!OMITTED.equals(effect) || !this.period.equals(period)) {
            return false;
        }
        if (dimension == null || !groupKey.containsKey(dimension)) {
            return true;
        }
        return member != null && member.equals(String.valueOf(groupKey.get(dimension)));
    }

    /** Whether this exclusion makes the value of the group identified by {@code groupKey} in {@code period} partial. */
    public boolean marksPartial(Map<String, Object> groupKey, String period) {
        if (!PARTIAL.equals(effect) || !this.period.equals(period)) {
            return false;
        }
        if (dimension == null || !groupKey.containsKey(dimension)) {
            return true;
        }
        return member != null && member.equals(String.valueOf(groupKey.get(dimension)));
    }
}

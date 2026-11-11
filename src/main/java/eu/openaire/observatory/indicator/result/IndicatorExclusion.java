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
 *   <li>{@link Effect#OMITTED}: the affected points are not in {@code data}. When {@code dimension} is one the
 *       result is grouped by, only that member's points are missing. Otherwise (the dimension was pinned
 *       by a filter, or no dimension is named) every point of the period is missing.</li>
 *   <li>{@link Effect#PARTIAL}: the period's points are present, but their values were computed without
 *       {@code member}, e.g. a total over 10 of 12 areas.</li>
 * </ul>
 */
public record IndicatorExclusion(
    String period,
    @JsonInclude(JsonInclude.Include.NON_NULL) String dimension,
    @JsonInclude(JsonInclude.Include.NON_NULL) String member,
    ExclusionReason reason,
    Effect effect
) {
    /** How the result reflects an exclusion. */
    public enum Effect {
        /** The affected points are left out of {@code data}. */
        OMITTED,
        /** The affected points are in {@code data}, computed without the excluded member. */
        PARTIAL
    }

    /** Nothing could be collected for {@code period}; its points are left out. */
    public static IndicatorExclusion omitted(int period, ExclusionReason reason) {
        return new IndicatorExclusion(String.valueOf(period), null, null, reason, Effect.OMITTED);
    }

    /** {@code member} of {@code dimension} could not be collected for {@code period}; its points are left out. */
    public static IndicatorExclusion omitted(int period, ExclusionReason reason, String dimension, String member) {
        return new IndicatorExclusion(String.valueOf(period), dimension, member, reason, Effect.OMITTED);
    }

    /** The period's values were computed without {@code member} of {@code dimension}. */
    public static IndicatorExclusion partial(int period, ExclusionReason reason, String dimension, String member) {
        return new IndicatorExclusion(String.valueOf(period), dimension, member, reason, Effect.PARTIAL);
    }

    /** Whether this exclusion accounts for a missing point of the group identified by {@code groupKey} in {@code period}. */
    public boolean appliesTo(Map<String, Object> groupKey, String period) {
        return matches(Effect.OMITTED, groupKey, period);
    }

    /** Whether this exclusion makes the value of the group identified by {@code groupKey} in {@code period} partial. */
    public boolean marksPartial(Map<String, Object> groupKey, String period) {
        return matches(Effect.PARTIAL, groupKey, period);
    }

    private boolean matches(Effect effect, Map<String, Object> groupKey, String period) {
        if (effect != this.effect || !this.period.equals(period)) {
            return false;
        }
        if (dimension == null || !groupKey.containsKey(dimension)) {
            return true;
        }
        return member != null && member.equals(String.valueOf(groupKey.get(dimension)));
    }
}

package eu.openaire.observatory.indicator.preset.statistics;

import com.fasterxml.jackson.annotation.JsonInclude;
import eu.openaire.observatory.indicator.result.CoveredScope;

import java.util.List;

/**
 * How a statistics block was computed and what it represents. The enums are for the UI to branch on;
 * {@code text} says the same in a sentence. {@code members} is what the values cover; {@code median}
 * how MEDIAN is taken (null when not requested); {@code foldedDimensions} the dimensions each country's
 * values were summed over before the statistics, so the block has no breakdown by them; {@code basis}
 * what the values are of, and {@code shareOf} the dimension SHARE values are shares over (null when
 * they are shares already, or for VALUE).
 */
public record StatisticsNote(
    StatisticsMethod method,
    StatisticsMethod.Weighting weighting,
    CoveredScope members,
    @JsonInclude(JsonInclude.Include.NON_NULL) MedianMethod median,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> foldedDimensions,
    StatisticsBasis basis,
    @JsonInclude(JsonInclude.Include.NON_NULL) String shareOf,
    String text
) {
    /** How MEDIAN picks its value. */
    public enum MedianMethod {
        /** The middle value; for an even count, the mean of the two middle values. */
        MEAN_OF_TWO_MIDDLE_VALUES
    }

    public StatisticsNote {
        foldedDimensions = foldedDimensions == null ? List.of() : List.copyOf(foldedDimensions);
        if (basis == null) {
            throw new IllegalArgumentException("basis is required");
        }
    }
}

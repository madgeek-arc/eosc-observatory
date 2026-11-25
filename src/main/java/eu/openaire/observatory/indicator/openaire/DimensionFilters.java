package eu.openaire.observatory.indicator.openaire;

import java.util.List;
import java.util.Objects;

/**
 * The filters a result-count sub-query accepts, all of which must hold. An empty list filters
 * nothing; a list of several values accepts any of them.
 */
public record DimensionFilters(
        GeographicScope scope, List<String> classificationCodes, List<String> fieldOfScienceCodes,
        List<String> goldOaLiterals, List<String> greenOaLiterals) {

    public DimensionFilters {
        Objects.requireNonNull(scope, "scope");
        classificationCodes = List.copyOf(classificationCodes);
        fieldOfScienceCodes = List.copyOf(fieldOfScienceCodes);
        goldOaLiterals = List.copyOf(goldOaLiterals);
        greenOaLiterals = List.copyOf(greenOaLiterals);
    }

    /** {@code scope} with no other filter. */
    public static DimensionFilters of(GeographicScope scope) {
        return new DimensionFilters(scope, List.of(), List.of(), List.of(), List.of());
    }
}

package eu.openaire.observatory.indicator.openaire;

import java.util.List;
import java.util.Objects;

/**
 * The independently-optional, AND-composed filters {@link OpenAireQueryBuilder}'s result-count
 * sub-queries accept — one OR'd list of literals per dimension. Kept as a single parameter object
 * rather than growing the sub-query methods' positional-argument list further.
 */
public record DimensionFilters(
        GeographicScope scope, List<String> classificationCodes, List<String> fieldOfScienceCodes,
        List<String> goldOaLiterals, List<String> greenOaLiterals) {

    public DimensionFilters {
        Objects.requireNonNull(scope, "scope");
        classificationCodes = classificationCodes == null ? List.of() : List.copyOf(classificationCodes);
        fieldOfScienceCodes = fieldOfScienceCodes == null ? List.of() : List.copyOf(fieldOfScienceCodes);
        goldOaLiterals = goldOaLiterals == null ? List.of() : List.copyOf(goldOaLiterals);
        greenOaLiterals = greenOaLiterals == null ? List.of() : List.copyOf(greenOaLiterals);
    }

    /** {@code scope} with no other filter. */
    public static DimensionFilters of(GeographicScope scope) {
        return new DimensionFilters(scope, List.of(), List.of(), List.of(), List.of());
    }
}

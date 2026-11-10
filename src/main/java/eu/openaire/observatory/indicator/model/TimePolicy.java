package eu.openaire.observatory.indicator.model;

/**
 * {@code comparisonSupported}: whether a time-series query may ask for a comparisonMode, which needs a
 * real value at each of two or more distinct periods.
 */
public record TimePolicy(
    boolean supported,
    MissingPeriodHandling missingPeriodHandling,
    boolean comparisonSupported
) {
}

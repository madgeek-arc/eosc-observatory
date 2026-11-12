package eu.openaire.observatory.indicator.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A whole-series summary statistic: collapses one series' values across the years of the queried
 * range into a single value. A different axis from {@link AggregationType}, which collapses the
 * values of several dimension members within one year.
 *
 * <p>Every type is computed only from the years that have a complete numeric value, so FIRST/LAST
 * and the change types fall back to the earliest/latest such year when the range's own endpoints
 * have no value. Year spans come from the years themselves, not from the number of values.
 */
@Schema(description = "Whole-series summary over the queried year range, computed per series.")
public enum SeriesAggregationType {

    @Schema(description = "Mean of the yearly values.")
    AVG(Kind.LEVEL),

    @Schema(description = "Median of the yearly values.")
    MEDIAN(Kind.LEVEL),

    @Schema(description = "Smallest yearly value.")
    MIN(Kind.LEVEL),

    @Schema(description = "Largest yearly value.")
    MAX(Kind.LEVEL),

    @Schema(description = "Value of the earliest year that has one.")
    FIRST(Kind.LEVEL),

    @Schema(description = "Value of the latest year that has one.")
    LAST(Kind.LEVEL),

    @Schema(description = "Sum of the yearly values. Only for indicators whose yearly values are per-year amounts (flows).")
    SUM(Kind.LEVEL),

    @Schema(description = "LAST - FIRST, in the indicator's unit (percentage points for percentages). Null with fewer than 2 years.")
    CHANGE(Kind.CHANGE),

    @Schema(description = "CHANGE / (last year - first year), in the indicator's unit per year. Null with fewer than 2 years.")
    AVG_ANNUAL_CHANGE(Kind.CHANGE_PER_YEAR),

    @Schema(description = "(LAST - FIRST) / FIRST x 100, in percent. Not for percentages. Null with fewer than 2 years or FIRST = 0.")
    RELATIVE_CHANGE(Kind.RELATIVE),

    @Schema(description = "Compound annual growth rate, ((LAST / FIRST)^(1 / (last year - first year)) - 1) x 100, in percent per year. "
        + "Not for percentages. Null with fewer than 2 years or a non-positive FIRST or LAST.")
    CAGR(Kind.RELATIVE_PER_YEAR);

    /** The unit a summary value is expressed in, relative to the indicator's own unit. */
    public enum ResultUnit {
        SAME,
        SAME_PER_YEAR,
        PERCENTAGE_POINT,
        PERCENTAGE_POINT_PER_YEAR,
        PERCENT,
        PERCENT_PER_YEAR
    }

    private enum Kind { LEVEL, CHANGE, CHANGE_PER_YEAR, RELATIVE, RELATIVE_PER_YEAR }

    private final Kind kind;

    SeriesAggregationType(Kind kind) {
        this.kind = kind;
    }

    /** Whether this type needs two distinct years (an earliest and a latest) to produce a value. */
    public boolean measuresChange() {
        return kind != Kind.LEVEL;
    }

    /** The unit of this type's value for an indicator displayed in {@code format}. */
    public ResultUnit resultUnit(IndicatorFormat format) {
        boolean percentage = format == IndicatorFormat.PERCENTAGE;
        return switch (kind) {
            case LEVEL -> ResultUnit.SAME;
            case CHANGE -> percentage ? ResultUnit.PERCENTAGE_POINT : ResultUnit.SAME;
            case CHANGE_PER_YEAR -> percentage ? ResultUnit.PERCENTAGE_POINT_PER_YEAR : ResultUnit.SAME_PER_YEAR;
            case RELATIVE -> ResultUnit.PERCENT;
            case RELATIVE_PER_YEAR -> ResultUnit.PERCENT_PER_YEAR;
        };
    }
}

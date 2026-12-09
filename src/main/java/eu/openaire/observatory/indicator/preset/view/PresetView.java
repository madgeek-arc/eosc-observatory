package eu.openaire.observatory.indicator.preset.view;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.List;
import java.util.Set;

/**
 * One or more selectable renderings of a preset indicator for the {@code countryScope}/{@code
 * timeScope} cell the actor's filters fall into.
 *
 * <p>A preset indicator carries a list of these, normally one per cell of the 2×2. Rendering stays entirely a UI decision — the backend only
 * publishes which styles make sense; nothing here is persisted on a saved dashboard.
 *
 * <p>{@code renderStyles} is usually a single entry. When it carries more than one, every entry
 * draws the *same* query response — switching styles never re-queries, because the query is
 * derived from the cell, not from which style is on screen — and the UI offers a
 * switcher between them, captioned with each entry's {@link RenderStyleOption#label()}.
 *
 * <p>A {@code null} on either axis matches both values of that axis.
 *
 * <p>{@code selector} is optional: when set, this view offers a breakdown dropdown over one
 * dimension (see {@link ViewSelector}). A {@code null} selector is omitted from the wire.
 *
 * <p>{@code fullWidth} is layout metadata only — {@code true} when this specific rendering needs
 * the whole dashboard width rather than sharing a row with another widget; {@code false} for
 * every other view. Most presets set it the same on every one of their views, but nothing
 * requires that — a preset can mix full-width and non-full-width views.
 *
 * <p>{@code viewQuery} is optional: when set, this cell runs that {@link ViewQuery} (its own
 * indicator, pinned filters and {@code groupBy}) instead of the preset's, and carries no
 * {@code selector}. A {@code null} viewQuery is omitted from the wire.
 *
 * <p>{@code classificationBreakdown}, when set, also groups this cell's data by {@code classification}
 * where its indicator binds that dimension for grouping.
 *
 * <p>{@code statisticsFolded} names the dimensions the aggregations across all countries sum away per
 * country: the per-country query never groups by them, and a country's rows that differ only in them
 * are added up before the countries are aggregated. Empty for most cells.
 *
 * <p>{@code statisticsShareOf} names the dimension the statistics can be given as shares over: each
 * holder's value divided by its total over that dimension's members, computed after folding. It is
 * never folded, and the cell must group by it. {@code statisticsAlreadyShare} marks a cell whose
 * values are shares already, so its statistics are shares as they are. At most one of the two is set.
 *
 * <p>None of these four is serialized.
 *
 * <p>{@code format} and {@code allowedSeriesAggregations} describe the payload this cell's query
 * returns. They are left unset in view templates and resolved by {@link #resolvedAgainst} from the
 * indicator the cell queries and the aggregation the cell runs: {@code format} is that
 * aggregation's {@link IndicatorDefinition#resultShape result format}, and
 * {@code allowedSeriesAggregations} those of its {@link IndicatorDefinition#seriesAggregations(AggregationType)}
 * that are in {@link #SERIES_AGGREGATIONS} — none for a {@link TimeScope#SINGLE_YEAR} cell, which has
 * no series to summarize.
 *
 * <p>{@code allowedAllCountriesAggregations} lists the aggregations that can collapse this cell's
 * values across every country, one value per period (see
 * {@link IndicatorDefinition#allCountriesAggregations}); resolved the same way.
 *
 * <p>{@code wholeScopeAvailable} says whether this cell's indicator has a value over the whole geographic
 * scope (see {@link eu.openaire.observatory.indicator.model.ScopeRollup}); resolved the same way.
 *
 * <p>The two aggregation lists and {@code wholeScopeAvailable} say what this cell computes. They are not
 * serialized: the wire carries a union of each per preset indicator instead (see
 * {@link eu.openaire.observatory.indicator.preset.IndicatorPreset}).
 */
public record PresetView(
    CountryScope countryScope,
    TimeScope timeScope,
    List<RenderStyleOption> renderStyles,
    @JsonInclude(JsonInclude.Include.NON_NULL) ViewSelector selector,
    boolean fullWidth,
    @JsonInclude(JsonInclude.Include.NON_NULL) ViewQuery viewQuery,
    @JsonIgnore boolean classificationBreakdown,
    @JsonIgnore Set<String> statisticsFolded,
    @JsonIgnore String statisticsShareOf,
    @JsonIgnore boolean statisticsAlreadyShare,
    @JsonInclude(JsonInclude.Include.NON_NULL) IndicatorFormat format,
    @JsonIgnore List<SeriesAggregationType> allowedSeriesAggregations,
    @JsonIgnore List<AggregationType> allowedAllCountriesAggregations,
    @JsonIgnore boolean wholeScopeAvailable
) {
    /**
     * The series aggregations a preset indicator may offer: the averages over the years, the latest
     * value and the change across the range. A cell offers those of them its indicator computes.
     */
    public static final List<SeriesAggregationType> SERIES_AGGREGATIONS = List.of(
        SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN, SeriesAggregationType.LAST,
        SeriesAggregationType.CHANGE);

    public PresetView {
        if (renderStyles == null || renderStyles.isEmpty()) {
            throw new IllegalArgumentException("renderStyles cannot be empty");
        }
        renderStyles = List.copyOf(renderStyles);
        statisticsFolded = statisticsFolded == null ? Set.of() : Set.copyOf(statisticsFolded);
        if (statisticsShareOf != null && statisticsFolded.contains(statisticsShareOf)) {
            throw new IllegalArgumentException("statisticsShareOf " + statisticsShareOf + " cannot be folded");
        }
        if (statisticsShareOf != null && statisticsAlreadyShare) {
            throw new IllegalArgumentException("A view's statistics are either derived shares or already shares");
        }
        allowedSeriesAggregations = allowedSeriesAggregations == null ? List.of() : List.copyOf(allowedSeriesAggregations);
        allowedAllCountriesAggregations = allowedAllCountriesAggregations == null
            ? List.of() : List.copyOf(allowedAllCountriesAggregations);
    }

    /** A view with its own render styles and selector that runs its preset's query. */
    public PresetView(CountryScope countryScope, TimeScope timeScope, List<RenderStyleOption> renderStyles,
                      ViewSelector selector, boolean fullWidth) {
        this(countryScope, timeScope, renderStyles, selector, fullWidth, null, false, Set.of(), null, false, null, List.of(), List.of(), false);
    }

    /** A single-style view with no selector, not full-width — the common case. */
    public PresetView(CountryScope countryScope, TimeScope timeScope, RenderStyle renderStyle) {
        this(countryScope, timeScope, List.of(new RenderStyleOption(renderStyle, null)), null, false);
    }

    /** A single-style view with a selector, not full-width. */
    public PresetView(CountryScope countryScope, TimeScope timeScope, RenderStyle renderStyle, ViewSelector selector) {
        this(countryScope, timeScope, List.of(new RenderStyleOption(renderStyle, null)), selector, false);
    }

    /** A copy with {@code fullWidth} set — used by the catalog to mark every view of a full-width preset. */
    public PresetView withFullWidth(boolean fullWidth) {
        return new PresetView(countryScope, timeScope, renderStyles, selector, fullWidth, viewQuery,
            classificationBreakdown, statisticsFolded, statisticsShareOf, statisticsAlreadyShare, format, allowedSeriesAggregations, allowedAllCountriesAggregations,
            wholeScopeAvailable);
    }

    /** A copy carrying a different set of switchable render styles — the cell and selector stay the same. */
    public PresetView withRenderStyles(List<RenderStyleOption> renderStyles) {
        return new PresetView(countryScope, timeScope, renderStyles, selector, fullWidth, viewQuery,
            classificationBreakdown, statisticsFolded, statisticsShareOf, statisticsAlreadyShare, format, allowedSeriesAggregations, allowedAllCountriesAggregations,
            wholeScopeAvailable);
    }

    /** A copy that runs {@code viewQuery} instead of its preset's query; the selector is dropped. */
    public PresetView withViewQuery(ViewQuery viewQuery) {
        return new PresetView(countryScope, timeScope, renderStyles, null, fullWidth, viewQuery,
            classificationBreakdown, statisticsFolded, statisticsShareOf, statisticsAlreadyShare, format, allowedSeriesAggregations, allowedAllCountriesAggregations,
            wholeScopeAvailable);
    }

    /** A copy whose data is also grouped by {@code classification} where its indicator binds it for grouping. */
    public PresetView withClassificationBreakdown() {
        return new PresetView(countryScope, timeScope, renderStyles, selector, fullWidth, viewQuery,
            true, statisticsFolded, statisticsShareOf, statisticsAlreadyShare, format, allowedSeriesAggregations, allowedAllCountriesAggregations,
            wholeScopeAvailable);
    }

    /** A copy whose aggregations across all countries sum {@code dimensions} away per country. */
    public PresetView withStatisticsFolded(String... dimensions) {
        return new PresetView(countryScope, timeScope, renderStyles, selector, fullWidth, viewQuery,
            classificationBreakdown, Set.of(dimensions), statisticsShareOf, statisticsAlreadyShare, format, allowedSeriesAggregations, allowedAllCountriesAggregations,
            wholeScopeAvailable);
    }

    /** A copy whose aggregations across all countries can be of each country's shares over {@code dimension}. */
    public PresetView withStatisticsShareOf(String dimension) {
        return new PresetView(countryScope, timeScope, renderStyles, selector, fullWidth, viewQuery,
            classificationBreakdown, statisticsFolded, dimension, false, format, allowedSeriesAggregations,
            allowedAllCountriesAggregations, wholeScopeAvailable);
    }

    /** A copy whose values are shares already, so its statistics are shares as they are. */
    public PresetView withStatisticsAlreadyShare() {
        return new PresetView(countryScope, timeScope, renderStyles, selector, fullWidth, viewQuery,
            classificationBreakdown, statisticsFolded, null, true, format, allowedSeriesAggregations,
            allowedAllCountriesAggregations, wholeScopeAvailable);
    }

    /** Whether this cell's statistics can be given as shares. */
    public boolean offersShares() {
        return statisticsShareOf != null || statisticsAlreadyShare;
    }

    /** {@code groupBy} without {@link #statisticsFolded()}: the grouping the aggregations across all countries keep. */
    public List<String> statisticsGroupBy(List<String> groupBy) {
        return groupBy.stream().filter(dimension -> !statisticsFolded.contains(dimension)).toList();
    }

    /**
     * A copy describing the payload of {@code queried}, the indicator this cell queries, grouped by
     * {@code groupBy} and aggregated by that grouping's default aggregation: its result format, its
     * series aggregations (none for a single-year cell), its aggregations across all countries, and
     * each render style's display format. The aggregations across all countries are those of
     * {@link #statisticsGroupBy}{@code (groupBy)}; a whole-scope value exists when {@code queried} has a
     * {@link eu.openaire.observatory.indicator.model.ScopeRollup}.
     */
    public PresetView resolvedAgainst(IndicatorDefinition queried, List<String> groupBy) {
        if (statisticsShareOf != null && !statisticsGroupBy(groupBy).contains(statisticsShareOf)) {
            throw new IllegalStateException("statisticsShareOf " + statisticsShareOf + " is not grouped by: " + groupBy);
        }
        AggregationType aggregation = queried.defaultAggregation(groupBy);
        List<SeriesAggregationType> seriesAggregations = timeScope == TimeScope.SINGLE_YEAR
            ? List.of()
            : queried.seriesAggregations(aggregation).stream().filter(SERIES_AGGREGATIONS::contains).toList();
        List<RenderStyleOption> resolvedStyles = renderStyles.stream()
            .map(RenderStyleOption::withDerivedDisplayFormat)
            .toList();
        return new PresetView(countryScope, timeScope, resolvedStyles, selector, fullWidth, viewQuery,
            classificationBreakdown, statisticsFolded, statisticsShareOf, statisticsAlreadyShare, queried.resultShape(aggregation).format(), seriesAggregations,
            queried.allCountriesAggregations(statisticsGroupBy(groupBy)), queried.scopeRollup().available());
    }

    /** The default style — the first entry of {@link #renderStyles()}, drawn before the actor picks a switcher tab. */
    public RenderStyle renderStyle() {
        return renderStyles.get(0).style();
    }
}

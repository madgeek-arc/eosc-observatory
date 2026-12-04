package eu.openaire.observatory.indicator.preset;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.model.IndicatorGroup;
import eu.openaire.observatory.indicator.preset.view.PresetView;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.preset.view.TimeScope;
import eu.openaire.observatory.indicator.preset.view.ViewQuery;
import eu.openaire.observatory.indicator.query.IndicatorFilter;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.query.TimeSeriesRequest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * One dashboard-ready preset indicator: a generic {@link IndicatorDefinition} with filter values
 * pinned ({@code presetFilters}) and presentation attached ({@code label}, {@code group}, {@code
 * views}, {@code format}). Held by {@link IndicatorPresetCatalog} and serialized straight to
 * the {@code GET /indicators/presets} wire — there is no separate DTO.
 *
 * <p>{@code views} lists the renderings that make sense for this preset — normally one per cell
 * of the {@code countryScope × timeScope} 2×2. The UI picks the entry matching the actor's
 * current filter state; the backend never decides or persists a rendering.
 *
 * <p>{@code format} is copied from the linked definition by the catalog (see
 * {@link #resolvedAgainst}); authored entries leave it {@code null}. Each view additionally carries
 * the format of the indicator that view queries, and the aggregations it can compute (see
 * {@link PresetView#resolvedAgainst}); the indicator is the preset's own unless the view has a
 * {@link ViewQuery}.
 *
 * <p>The wire carries the aggregations once per preset indicator, each as a union over the cells that
 * compute it: {@link #allowedSeriesAggregations()} over every view, what a query may ask for;
 * {@link #allowedAllCountriesAggregations()} over the selected-countries cells and
 * {@link #wholeScopeAvailable()} over the all-countries cells, what a statistics request may ask for
 * (see {@link #acrossCountriesView} and {@link #wholeScopeView}). A requested aggregation the matched
 * view can't compute is skipped (see {@link #computable}).
 *
 * <p>{@code labels} ({@link PresetValueLabels}) lets a preset name the display strings its query
 * results carry — a raw per-country status value like {@code "YES"} maps to
 * {@code "Has national monitoring"}, a gap-filled {@code null} year to {@code "N/A"} — so the UI
 * can use the values straight as chart legend labels. It serializes flat as
 * {@code valueLabels}/{@code missingValueLabel} (both omitted when empty) and is applied to the
 * {@code POST /indicators/presets/{id}/query} response by {@link PresetValueLabeler}; the generic
 * {@code POST /indicators/query} endpoint is untouched. {@link PresetValueLabels#NONE} for every
 * preset whose raw values are already display-ready.
 */
public record IndicatorPreset(
    String id,
    String label,
    IndicatorGroup group,
    List<PresetView> views, // renderings that make sense for this preset; UI picks by the actor's filter state
    IndicatorFormat format, // the ALL_COUNTRIES/SINGLE_YEAR view's, resolved by IndicatorPresetCatalog
    String indicatorCode, // must resolve in IndicatorDefinitionCatalog
    Map<String, List<String>> presetFilters, // dimensionCode -> values; empty when none needed
    @JsonIgnore PresetValueLabels labels, // legend labels for this preset's raw values; serialized flat, see valueLabels()/missingValueLabel()
    @JsonIgnore int order // this preset indicator's rank within {@code group}; drives catalog ordering, not exposed on the wire
) {
    public IndicatorPreset {
        labels = labels != null ? labels : PresetValueLabels.NONE;
    }

    /** The series aggregations some view computes, in declaration order: what a preset query may request. */
    @JsonProperty("allowedSeriesAggregations")
    public List<SeriesAggregationType> allowedSeriesAggregations() {
        return Arrays.stream(SeriesAggregationType.values())
            .filter(type -> views.stream().anyMatch(view -> view.allowedSeriesAggregations().contains(type)))
            .toList();
    }

    /**
     * The aggregations across all countries some selected-countries cell computes, in
     * {@link IndicatorDefinition#ALL_COUNTRIES_AGGREGATIONS} order: what a statistics request may ask for.
     */
    @JsonProperty("allowedAllCountriesAggregations")
    public List<AggregationType> allowedAllCountriesAggregations() {
        return IndicatorDefinition.ALL_COUNTRIES_AGGREGATIONS.stream()
            .filter(type -> viewsAt(CountryScope.SELECTED_COUNTRIES)
                .anyMatch(view -> view.allowedAllCountriesAggregations().contains(type)))
            .toList();
    }

    /**
     * Whether some all-countries cell has a value over the whole geographic scope: whether a statistics
     * request may ask for it.
     */
    @JsonProperty("wholeScopeAvailable")
    public boolean wholeScopeAvailable() {
        return viewsAt(CountryScope.ALL_COUNTRIES).anyMatch(PresetView::wholeScopeAvailable);
    }

    private Stream<PresetView> viewsAt(CountryScope countryScope) {
        return views.stream().filter(view -> view.countryScope() == null || view.countryScope() == countryScope);
    }

    /**
     * The cell the statistics across all countries of {@code timeScope} are computed on: the
     * selected-countries one, whose query returns one value per country.
     */
    public PresetView acrossCountriesView(TimeScope timeScope) {
        return viewAt(CountryScope.SELECTED_COUNTRIES, timeScope);
    }

    /**
     * The cell the whole-scope value of {@code timeScope} is computed on: the all-countries one, whose
     * query covers the countries taken together.
     */
    public PresetView wholeScopeView(TimeScope timeScope) {
        return viewAt(CountryScope.ALL_COUNTRIES, timeScope);
    }

    /**
     * {@code scope} keeping only the series aggregations the view it selects computes, in requested
     * order; none when no view matches.
     */
    public PresetScope computable(PresetScope scope) {
        PresetView view = viewFor(scope.countries(), scope.yearFrom(), scope.yearTo());
        List<SeriesAggregationType> series = view == null ? List.of() : view.allowedSeriesAggregations();
        return scope.withSeriesAggregations(scope.seriesAggregations().stream().filter(series::contains).toList());
    }

    /** Raw data-point value -&gt; display label; empty when the raw values are already display-ready. */
    @JsonProperty("valueLabels")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public Map<String, String> valueLabels() {
        return labels.values();
    }

    /** Display label for a null (gap-filled) data-point value; {@code null} to leave nulls as-is. */
    @JsonProperty("missingValueLabel")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String missingValueLabel() {
        return labels.missingValue();
    }

    /**
     * A copy with every view resolved against the indicator it queries (looked up through
     * {@code definitions}) and the aggregation its cell runs, and {@code format} taken from the
     * ALL_COUNTRIES/SINGLE_YEAR view that runs the preset's own query, falling back to
     * {@code definition}'s (the preset's own indicator) when there is none. Called once, at catalog
     * construction.
     */
    public IndicatorPreset resolvedAgainst(
            IndicatorDefinition definition, Function<String, IndicatorDefinition> definitions) {
        List<PresetView> resolvedViews = views.stream()
            .map(view -> {
                IndicatorDefinition queried = view.viewQuery() != null
                    ? definitions.apply(view.viewQuery().indicatorCode())
                    : definition;
                List<String> groupBy = view.viewQuery() != null
                    ? view.viewQuery().groupBy()
                    : groupByFor(queried, view,
                        view.countryScope() != null ? view.countryScope() : CountryScope.ALL_COUNTRIES);
                return view.resolvedAgainst(queried, groupBy);
            })
            .toList();
        IndicatorFormat resolvedFormat = resolvedViews.stream()
            .filter(view -> view.viewQuery() == null
                && view.countryScope() != CountryScope.SELECTED_COUNTRIES
                && view.timeScope() != TimeScope.TIME_RANGE)
            .map(PresetView::format)
            .findFirst()
            .orElse(definition.format());
        return new IndicatorPreset(
            id, label, group, resolvedViews, resolvedFormat,
            indicatorCode, presetFilters, labels, order);
    }

    /** A copy carrying {@code labels} — used by the catalog to attach a preset's legend labels. */
    public IndicatorPreset withValueLabels(PresetValueLabels labels) {
        return new IndicatorPreset(id, label, group, views, format,
            indicatorCode, presetFilters, labels, order);
    }

    /** Starts a fluent definition of a catalog preset — see {@link Builder}. */
    public static Builder builder(String id, String label, IndicatorGroup group) {
        return new Builder(id, label, group);
    }

    /**
     * Fluent, named replacement for positionally assembling an {@link IndicatorPreset} — every field
     * beyond {@code id}/{@code label}/{@code group} is set by a named call instead of an easily
     * mis-ordered positional argument. {@code format} is never settable here: it is always {@code null}
     * until {@link #resolvedAgainst} fills it in at catalog-construction time. Cross-definition
     * invariants (id/order uniqueness, selector/render-style/value-label validity against the linked
     * {@link IndicatorDefinition}) are still {@link IndicatorPresetCatalog}'s job, run once over the
     * built catalog — {@link #build()} only enforces what is checkable without that definition.
     */
    public static final class Builder {
        private final String id;
        private final String label;
        private final IndicatorGroup group;
        private List<PresetView> views;
        private String indicatorCode;
        private Map<String, List<String>> presetFilters = Map.of();
        private PresetValueLabels valueLabels = PresetValueLabels.NONE;
        private boolean fullWidth = false;
        private Integer order;

        private Builder(String id, String label, IndicatorGroup group) {
            this.id = Objects.requireNonNull(id, "id");
            this.label = Objects.requireNonNull(label, "label");
            this.group = Objects.requireNonNull(group, "group");
        }

        public Builder views(List<PresetView> views) {
            this.views = views;
            return this;
        }

        public Builder indicatorCode(String indicatorCode) {
            this.indicatorCode = indicatorCode;
            return this;
        }

        public Builder presetFilters(Map<String, List<String>> presetFilters) {
            this.presetFilters = presetFilters;
            return this;
        }

        public Builder valueLabels(PresetValueLabels valueLabels) {
            this.valueLabels = valueLabels;
            return this;
        }

        /** Marks every view full-width, applied at {@link #build()} time. */
        public Builder fullWidth() {
            this.fullWidth = true;
            return this;
        }

        public Builder order(int order) {
            this.order = order;
            return this;
        }

        public IndicatorPreset build() {
            Objects.requireNonNull(indicatorCode, () -> "Preset '" + id + "' has no indicatorCode");
            if (views == null || views.isEmpty()) {
                throw new IllegalStateException("Preset '" + id + "' has no views");
            }
            if (order == null) {
                throw new IllegalStateException("Preset '" + id + "' has no order");
            }
            List<PresetView> resolvedViews = fullWidth
                ? views.stream().map(view -> view.withFullWidth(true)).toList()
                : views;
            return new IndicatorPreset(id, label, group, resolvedViews, null,
                indicatorCode, presetFilters, valueLabels, order);
        }
    }

    /**
     * Merges this preset's indicatorCode/presetFilters into {@code request}; {@code
     * request.indicatorCode()} is ignored. Every other field passes through unchanged;
     * {@code request.filters()} is appended after the preset filters.
     *
     * @throws PresetFilterConflictException if request.filters() names an already-preset dimension.
     */
    IndicatorQuery toIndicatorQuery(IndicatorQuery request) {
        return toIndicatorQuery(request, indicatorCode, presetFilters);
    }

    private IndicatorQuery toIndicatorQuery(
            IndicatorQuery request, String code, Map<String, List<String>> pinnedFilters) {
        List<IndicatorFilter> merged = new ArrayList<>();
        pinnedFilters.forEach((dimensionCode, values) -> merged.add(IndicatorFilter.of(dimensionCode, values)));
        for (IndicatorFilter filter : request.filters()) {
            if (pinnedFilters.containsKey(filter.dimension())) {
                throw new PresetFilterConflictException(id, filter.dimension());
            }
            merged.add(filter);
        }

        return new IndicatorQuery(
            code, request.aggregation(), merged, request.groupBy(), request.timeSeries(),
            request.comparisonMode(), request.sort(), request.limit(), request.seriesAggregations()
        );
    }

    /**
     * Builds the query for this preset from {@code countries}/{@code yearFrom}/{@code yearTo}/
     * {@code seriesAggregations}. {@code countries}, if given, becomes a country filter. When
     * {@code indicator.timePolicy().supported()}, the year range becomes a {@link TimeSeriesRequest};
     * otherwise {@code yearTo} becomes a single {@code surveyYear} EQ filter and {@code yearFrom} is
     * unused.
     *
     * <p>{@code groupBy} is derived from {@code views}: the backend computes the same
     * {@code (countryScope, timeScope)} cell the UI would render, then —
     * <ul>
     *   <li>if that view carries a {@link PresetView#selector()} (the "distribution" presets), it
     *       groups by the selector's dimension so one series comes back per member; the UI shows the
     *       member the actor picked. {@code country} is added only for the selected-countries cells,
     *       and {@code classification} only for a cell with {@link PresetView#classificationBreakdown()} set
     *       (and only when the backing indicator binds it for grouping);
     *   <li>otherwise it groups by country exactly when that view's
     *       {@link eu.openaire.observatory.indicator.preset.view.RenderStyle#perCountryBreakdown()}.
     * </ul>
     */
    public IndicatorQuery toIndicatorQuery(
            IndicatorDefinition indicator, List<String> countries, Integer yearFrom, Integer yearTo,
            List<SeriesAggregationType> seriesAggregations) {
        return toIndicatorQuery(indicator, CountryScope.of(countries), countries, yearFrom, yearTo, seriesAggregations);
    }

    /**
     * The query of the {@code (countryScope, timeScope of yearFrom..yearTo)} cell with no country filter:
     * the same grouping and pinned filters as {@link #toIndicatorQuery(IndicatorDefinition, List, Integer,
     * Integer, List)} builds for any selection falling into that cell, over every country.
     */
    public IndicatorQuery toCellQuery(IndicatorDefinition indicator, CountryScope countryScope, Integer yearFrom, Integer yearTo) {
        return toIndicatorQuery(indicator, countryScope, List.of(), yearFrom, yearTo, List.of());
    }

    private IndicatorQuery toIndicatorQuery(
            IndicatorDefinition indicator, CountryScope countryScope, List<String> countries, Integer yearFrom,
            Integer yearTo, List<SeriesAggregationType> seriesAggregations) {
        List<IndicatorFilter> filters = new ArrayList<>();
        if (countries != null && !countries.isEmpty()) {
            filters.add(IndicatorFilter.of(IndicatorCodes.COUNTRY_DIMENSION, countries));
        }
        TimeSeriesRequest timeSeries = null;
        if (indicator.timePolicy().supported()) {
            timeSeries = new TimeSeriesRequest(yearFrom, yearTo, null);
        } else if (yearTo != null) {
            filters.add(new IndicatorFilter(IndicatorCodes.SURVEY_YEAR_DIMENSION, FilterOperator.EQ, List.of(yearTo)));
        }
        List<SeriesAggregationType> resolvedSeriesAggregations = seriesAggregations == null ? List.of() : seriesAggregations;
        PresetView matched = viewAt(countryScope, TimeScope.of(yearFrom, yearTo));
        if (matched != null && matched.viewQuery() != null) {
            ViewQuery viewQuery = matched.viewQuery();
            return toIndicatorQuery(new IndicatorQuery(
                viewQuery.indicatorCode(), null, filters, viewQuery.groupBy(), timeSeries, null,
                List.of(), null, resolvedSeriesAggregations), viewQuery.indicatorCode(), viewQuery.presetFilters());
        }
        return toIndicatorQuery(new IndicatorQuery(
            indicatorCode, null, filters, groupByFor(indicator, matched, countryScope), timeSeries, null,
            List.of(), null, resolvedSeriesAggregations));
    }

    /**
     * The view whose {@code (countryScope, timeScope)} cell the given filter state falls into, or
     * {@code null} if the preset has none.
     */
    public PresetView viewFor(List<String> countries, Integer yearFrom, Integer yearTo) {
        return viewAt(CountryScope.of(countries), TimeScope.of(yearFrom, yearTo));
    }

    /** The first view matching the {@code (countryScope, timeScope)} cell, or {@code null}. */
    public PresetView viewAt(CountryScope countryScope, TimeScope timeScope) {
        return views.stream()
            .filter(view -> (view.countryScope() == null || view.countryScope() == countryScope)
                && (view.timeScope() == null || view.timeScope() == timeScope))
            .findFirst()
            .orElse(null);
    }

    /** The indicator the matched cell queries: its {@link ViewQuery}'s if it has one, else the preset's. */
    public String indicatorCodeFor(List<String> countries, Integer yearFrom, Integer yearTo) {
        return indicatorCodeAt(CountryScope.of(countries), TimeScope.of(yearFrom, yearTo));
    }

    /** The indicator the {@code (countryScope, timeScope)} cell queries: its {@link ViewQuery}'s if it has one, else the preset's. */
    public String indicatorCodeAt(CountryScope countryScope, TimeScope timeScope) {
        PresetView matched = viewAt(countryScope, timeScope);
        return matched != null && matched.viewQuery() != null ? matched.viewQuery().indicatorCode() : indicatorCode;
    }

    private static List<String> groupByFor(IndicatorDefinition indicator, PresetView matched, CountryScope countryScope) {
        if (matched == null) {
            return List.of();
        }
        if (matched.selector() != null) {
            List<String> groupBy = new ArrayList<>();
            groupBy.add(matched.selector().dimension());
            if (matched.classificationBreakdown()
                    && indicator.binds(IndicatorCodes.CLASSIFICATION_DIMENSION, DimensionUsage.GROUP)) {
                groupBy.add(IndicatorCodes.CLASSIFICATION_DIMENSION);
            }
            if (countryScope == CountryScope.SELECTED_COUNTRIES) {
                groupBy.add(IndicatorCodes.COUNTRY_DIMENSION);
            }
            return List.copyOf(groupBy);
        }
        return matched.renderStyle().perCountryBreakdown()
            ? List.of(IndicatorCodes.COUNTRY_DIMENSION) : List.of();
    }
}

package eu.openaire.observatory.indicator.openaire;

import com.fasterxml.jackson.databind.node.ObjectNode;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.handler.IndicatorResults;
import eu.openaire.observatory.indicator.handler.IndicatorQueryHandler;
import eu.openaire.observatory.indicator.handler.HandlerKeys;
import eu.openaire.observatory.indicator.handler.ProviderIndicatorRoutes;
import eu.openaire.observatory.indicator.handler.RatioPercentage;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.plan.ResolvedFilter;
import org.springframework.stereotype.Service;

import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Real handler for OpenAIRE-sourced indicators, serving
 * publications.access_status_share and datasets.access_status_share (both RATIO, requiring an
 * accessStatus filter to pick which share is returned — a single EQ value returns that exact
 * status's share; NOT_EQ or a multi-value IN aggregates several statuses together, e.g. NOT_EQ OA
 * for the full non-open share; same query shape, just entity=publication vs entity=dataset),
 * publications.count, datasets.count, and software.count (all MEASURE, optionally filtered/grouped
 * by accessStatus — the three are otherwise identical, just entity=publication vs entity=dataset vs
 * entity=software). All five support country as an EQ/IN filter (one or more countries OR'd
 * together; absent means every country of the configured GeographicScopeStrategy), as a groupBy
 * (fans out into one row per country in a single extra sub-query, via OpenAireQueryBuilder's native
 * groupBy queries — not a query-per-country loop), or both at once — the filter then narrows which
 * countries the breakdown fans out over. publications.count/datasets.count/software.count
 * are also filterable/groupable by classification (document/output type), and publications.count
 * additionally by fieldOfScience.
 *
 * <p>Each sub-query covers every requested year and groups by year. A year or breakdown value
 * without a row counts 0, so a count has a value for every period and reported breakdown value; a
 * share is null where its denominator is 0.
 *
 * <p>publications.access_status_share's denominator ("total") is explicitly scoped to the 4 known
 * access-mode values (OA/Closed/Embargoed/Restricted, OR'd together), matching observatory-ui's own
 * OAPublicationVSClosed exactly — confirmed live against a 2023 mismatch where an unrestricted count
 * (no access-mode filter at all) pulled in ~21% more results than the legacy UI's definition of
 * "total", producing a materially wrong share. datasets.access_status_share reuses the exact same
 * denominator scoping, just entity=dataset.
 */
@Service
public class OpenAireStatsToolIndicatorQueryHandler implements IndicatorQueryHandler {

    public static final String HANDLER_KEY = HandlerKeys.OPENAIRE_STATS_TOOL;

    private static final String ACCESS_STATUS_DIMENSION = IndicatorCodes.ACCESS_STATUS_DIMENSION;
    private static final String COUNTRY_DIMENSION = IndicatorCodes.COUNTRY_DIMENSION;
    private static final String CLASSIFICATION_DIMENSION = IndicatorCodes.CLASSIFICATION_DIMENSION;
    private static final String FIELD_OF_SCIENCE_DIMENSION = IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION;
    private static final String GOLD_OA_DIMENSION = IndicatorCodes.GOLD_OA_DIMENSION;
    private static final String GREEN_OA_DIMENSION = IndicatorCodes.GREEN_OA_DIMENSION;
    private static final String OA_LICENSE_STATUS_DIMENSION = IndicatorCodes.OA_LICENSE_STATUS_DIMENSION;

    /** At most one of these is an active groupBy at a time — the legacy UI never breaks down by more than one. */
    private static final List<String> BREAKDOWN_DIMENSIONS =
        List.of(COUNTRY_DIMENSION, CLASSIFICATION_DIMENSION, FIELD_OF_SCIENCE_DIMENSION);

    private final OpenAireQueryBuilder queryBuilder;
    private final OpenAireStatsToolClient client;
    private final GeographicScopeStrategy scopes;

    private final ProviderIndicatorRoutes routes = new ProviderIndicatorRoutes(HANDLER_KEY, Map.ofEntries(
            Map.entry(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE, plan -> queryAccessStatusShare(plan, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION)),
            Map.entry(IndicatorCodes.DATASETS_ACCESS_STATUS_SHARE, plan -> queryAccessStatusShare(plan, OpenAireQueryBuilder.RESULT_TYPE_DATASET)),
            Map.entry(IndicatorCodes.PUBLICATIONS_COUNT, plan -> queryResultCount(plan, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION)),
            Map.entry(IndicatorCodes.DATASETS_COUNT, plan -> queryResultCount(plan, OpenAireQueryBuilder.RESULT_TYPE_DATASET)),
            Map.entry(IndicatorCodes.SOFTWARE_COUNT, plan -> queryResultCount(plan, OpenAireQueryBuilder.RESULT_TYPE_SOFTWARE)),
            Map.entry(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT, this::queryOaLicenseStatusCount)
    ));

    public OpenAireStatsToolIndicatorQueryHandler(OpenAireQueryBuilder queryBuilder, OpenAireStatsToolClient client,
                                                  GeographicScopeStrategy scopes) {
        this.queryBuilder = queryBuilder;
        this.client = client;
        this.scopes = scopes;
    }

    @Override
    public String handlerKey() {
        return HANDLER_KEY;
    }

    @Override
    public Set<String> supportedIndicatorKeys() {
        return routes.keys();
    }

    @Override
    public IndicatorResult execute(IndicatorExecutionPlan plan) {
        return routes.execute(plan);
    }

    private IndicatorResult queryAccessStatusShare(IndicatorExecutionPlan plan, String resultType) {
        List<OpenAireAccessMode> numeratorModes = resolveNumeratorModes(plan);
        List<String> groupByCodes = plan.groupByCodes();
        List<Period> periods = resolvePeriods(plan);

        if (groupByCodes.contains(COUNTRY_DIMENSION)) {
            return queryAccessStatusShareByCountry(plan, numeratorModes, periods, groupByCodes, resultType);
        }

        DimensionFilters filters = DimensionFilters.of(scopeOf(plan));
        YearRange years = yearsOf(periods);
        List<Counts> counts = fetchCounts(List.of(
            queryBuilder.resultCountSubQuery(years, numeratorModes, filters, resultType),
            queryBuilder.resultCountSubQuery(years, List.of(OpenAireAccessMode.values()), filters, resultType)), years);

        List<IndicatorDataPoint> data = new ArrayList<>();
        for (Period period : periods) {
            long numerator = counts.get(0).of(period.year(), List.of());
            long denominator = counts.get(1).of(period.year(), List.of());
            data.add(new IndicatorDataPoint(period.dimensions(), RatioPercentage.of(numerator, denominator)));
        }

        return IndicatorResults.of(plan, plan.resultDimensions(List.of()), data);
    }

    private IndicatorResult queryAccessStatusShareByCountry(
            IndicatorExecutionPlan plan, List<OpenAireAccessMode> numeratorModes, List<Period> periods,
            List<String> groupByCodes, String resultType) {
        GeographicScope scope = scopeOf(plan);
        DimensionFilters filters = DimensionFilters.of(scope);
        YearRange years = yearsOf(periods);
        List<Counts> counts = fetchCounts(List.of(
            queryBuilder.resultCountByGroupSubQuery(years, numeratorModes, resultType, COUNTRY_DIMENSION, filters),
            queryBuilder.resultCountByGroupSubQuery(
                years, List.of(OpenAireAccessMode.values()), resultType, COUNTRY_DIMENSION, filters)), years);
        Counts numerators = counts.get(0);
        Counts denominators = counts.get(1);

        List<IndicatorDataPoint> data = new ArrayList<>();
        for (Period period : periods) {
            for (List<String> key : breakdownKeys(List.of(denominators), List.of(COUNTRY_DIMENSION), scope)) {
                Object value = RatioPercentage.of(numerators.of(period.year(), key), denominators.of(period.year(), key));
                Map<String, Object> dimensions = new LinkedHashMap<>();
                dimensions.put(COUNTRY_DIMENSION, key.get(0));
                dimensions.putAll(period.dimensions());
                data.add(new IndicatorDataPoint(dimensions, value));
            }
        }

        return IndicatorResults.of(plan, plan.resultDimensions(groupByCodes), data);
    }

    /**
     * Shared by publications.count and datasets.count — same query shape, just entity=publication vs
     * entity=dataset. At most one of country/classification/fieldOfScience is treated as the active
     * "fan out into one row per value" breakdown (whichever appears first in BREAKDOWN_DIMENSIONS).
     * A filter on any of the 3 always narrows the results, regardless of whether that same dimension
     * is also the active breakdown — filtering and grouping the same dimension composes exactly like
     * any other filter (narrows which values the breakdown fans out over), same as
     * country-filtered fieldOfScience/classification groupBy already did. The accessStatus
     * cross-product (one sub-query per requested access mode) composes independently, same as before
     * this method also handled non-country breakdowns.
     */
    private IndicatorResult queryResultCount(IndicatorExecutionPlan plan, String resultType) {
        List<String> groupByCodes = plan.groupByCodes();
        List<OpenAireAccessMode> accessModes = resolveAccessModeGroupValues(plan, groupByCodes);
        String breakdownDimension = BREAKDOWN_DIMENSIONS.stream().filter(groupByCodes::contains).findFirst().orElse(null);
        List<String> classificationCodes = plan.filterValues(CLASSIFICATION_DIMENSION);
        List<String> fieldOfScienceCodes = plan.filterValues(FIELD_OF_SCIENCE_DIMENSION);
        List<String> goldOaLiterals = plan.filterValues(GOLD_OA_DIMENSION).stream()
            .map(code -> OpenAireBooleanFlag.fromCatalogCode(code).openAireLiteral()).toList();
        List<String> greenOaLiterals = plan.filterValues(GREEN_OA_DIMENSION).stream()
            .map(code -> OpenAireBooleanFlag.fromCatalogCode(code).openAireLiteral()).toList();
        GeographicScope scope = scopeOf(plan);
        DimensionFilters filters = new DimensionFilters(scope, classificationCodes, fieldOfScienceCodes, goldOaLiterals, greenOaLiterals);
        List<Period> periods = resolvePeriods(plan);

        List<OpenAireOaLicenseStatus> licenseStatuses = resolveOaLicenseStatusGroupValues(plan, groupByCodes);
        boolean byLicenseStatus = licenseStatuses.get(0) != null;

        record Variant(OpenAireAccessMode accessMode, OpenAireOaLicenseStatus licenseStatus) {
        }

        List<Variant> variants = byLicenseStatus
            ? licenseStatuses.stream().map(status -> new Variant(status.accessMode(), status)).toList()
            : accessModes.stream().map(mode -> new Variant(mode, null)).toList();
        YearRange years = yearsOf(periods);
        List<ObjectNode> subQueries = new ArrayList<>();
        for (Variant variant : variants) {
            List<OpenAireAccessMode> modes = variant.accessMode() == null ? List.of() : List.of(variant.accessMode());
            String licenseField = variant.licenseStatus() == null ? null : variant.licenseStatus().licenseField();
            subQueries.add(breakdownDimension != null
                ? queryBuilder.resultCountByGroupSubQuery(years, modes, licenseField, resultType, breakdownDimension, filters)
                : queryBuilder.resultCountSubQuery(years, modes, licenseField, filters, resultType));
        }
        List<Counts> counts = fetchCounts(subQueries, years);
        List<String> breakdown = breakdownDimension == null ? List.of() : List.of(breakdownDimension);
        List<List<String>> keys = breakdownKeys(counts, breakdown, scope);

        List<IndicatorDataPoint> data = new ArrayList<>();
        for (Period period : periods) {
            for (int v = 0; v < variants.size(); v++) {
                Variant variant = variants.get(v);
                Map<String, Object> baseDimensions = new LinkedHashMap<>();
                if (groupByCodes.contains(ACCESS_STATUS_DIMENSION)) {
                    baseDimensions.put(ACCESS_STATUS_DIMENSION, variant.accessMode().name());
                }
                if (groupByCodes.contains(OA_LICENSE_STATUS_DIMENSION)) {
                    baseDimensions.put(OA_LICENSE_STATUS_DIMENSION, variant.licenseStatus().name());
                }
                baseDimensions.putAll(period.dimensions());

                for (List<String> key : keys) {
                    Map<String, Object> dimensions = new LinkedHashMap<>(baseDimensions);
                    if (breakdownDimension != null) {
                        dimensions.put(breakdownDimension, key.get(0));
                    }
                    data.add(new IndicatorDataPoint(dimensions, counts.get(v).of(period.year(), key)));
                }
            }
        }

        return IndicatorResults.of(plan, plan.resultDimensions(groupByCodes), data);
    }

    /**
     * publications.oa_license_status_count: one sub-query per requested oaLicenseStatus,
     * always grouped by year and classification (its only mandatory groupable binding) — europe_monitor-profiled,
     * confirmed live. {@code oaLicenseStatus} is optional: an EQ/IN filter picks the status(es);
     * grouping by it instead fans out all five (used by the "distribution of access types" preset);
     * with neither, a single unfiltered total per classification is returned. An optional country
     * filter narrows to one or more specific countries instead of the whole geographic scope; an optional country
     * groupBy additionally fans out into one row per (classification, country) pair — confirmed live
     * as a genuine two-select-group-field query against the europe_monitor profile, returning
     * {@code [count, year, classification, country]} rows.
     */
    private IndicatorResult queryOaLicenseStatusCount(IndicatorExecutionPlan plan) {
        List<String> groupByCodes = plan.groupByCodes();
        List<OpenAireOaLicenseStatus> statuses = resolveOaLicenseStatusGroupValues(plan, groupByCodes);
        GeographicScope scope = scopeOf(plan);
        boolean byStatus = groupByCodes.contains(OA_LICENSE_STATUS_DIMENSION);
        boolean byCountry = groupByCodes.contains(COUNTRY_DIMENSION);
        List<Period> periods = resolvePeriods(plan);

        YearRange years = yearsOf(periods);
        List<Counts> counts = fetchCounts(statuses.stream()
            .map(status -> queryBuilder.oaLicenseStatusSubQuery(years, status, scope, byCountry))
            .toList(), years);
        List<String> breakdown = byCountry
            ? List.of(CLASSIFICATION_DIMENSION, COUNTRY_DIMENSION)
            : List.of(CLASSIFICATION_DIMENSION);
        List<List<String>> keys = breakdownKeys(counts, breakdown, scope);

        List<IndicatorDataPoint> data = new ArrayList<>();
        for (Period period : periods) {
            for (int s = 0; s < statuses.size(); s++) {
                OpenAireOaLicenseStatus status = statuses.get(s);
                for (List<String> key : keys) {
                    Map<String, Object> dimensions = new LinkedHashMap<>();
                    if (byStatus && status != null) {
                        dimensions.put(OA_LICENSE_STATUS_DIMENSION, status.name());
                    }
                    for (int d = 0; d < breakdown.size(); d++) {
                        dimensions.put(breakdown.get(d), key.get(d));
                    }
                    dimensions.putAll(period.dimensions());
                    data.add(new IndicatorDataPoint(dimensions, counts.get(s).of(period.year(), key)));
                }
            }
        }

        List<String> dimensionKeys = new ArrayList<>();
        if (byStatus) {
            dimensionKeys.add(OA_LICENSE_STATUS_DIMENSION);
        }
        dimensionKeys.add(CLASSIFICATION_DIMENSION);
        if (byCountry) {
            dimensionKeys.add(COUNTRY_DIMENSION);
        }
        return IndicatorResults.of(plan, plan.resultDimensions(dimensionKeys), data);
    }

    /** The countries the plan's query covers: its country filter's, or the strategy's own when it has none. */
    private GeographicScope scopeOf(IndicatorExecutionPlan plan) {
        return scopes.scopeFor(plan.filterValues(COUNTRY_DIMENSION));
    }

    /** The counts of each sub-query, in order. */
    private List<Counts> fetchCounts(List<ObjectNode> subQueries, YearRange years) {
        return fetchSeries(subQueries).stream().map(rows -> Counts.of(rows, years)).toList();
    }

    /**
     * The breakdown values to report for every period and sub-query: each combination of the values
     * seen for each dimension in any year of any series, plus every country the scope is known to
     * cover. A combination without a row counts 0. A single empty key when there is no breakdown.
     */
    private static List<List<String>> breakdownKeys(List<Counts> counts, List<String> breakdown, GeographicScope scope) {
        List<List<String>> keys = List.of(List.of());
        for (int d = 0; d < breakdown.size(); d++) {
            Set<String> values = new LinkedHashSet<>();
            if (breakdown.get(d).equals(COUNTRY_DIMENSION)) {
                values.addAll(scope.knownCountries());
            }
            for (Counts series : counts) {
                for (List<String> key : series.keys()) {
                    values.add(key.get(d));
                }
            }
            List<List<String>> extended = new ArrayList<>();
            for (List<String> key : keys) {
                for (String value : values) {
                    List<String> longer = new ArrayList<>(key);
                    longer.add(value);
                    extended.add(longer);
                }
            }
            keys = extended;
        }
        return keys;
    }

    /** One response series per sub-query, in order, over as many requests as their length needs. */
    private List<List<List<String>>> fetchSeries(List<ObjectNode> subQueries) {
        List<List<ObjectNode>> batches = queryBuilder.requestBatches(subQueries);
        List<List<List<String>>> series = new ArrayList<>();
        for (List<ObjectNode> batch : batches) {
            List<List<List<String>>> fetched = client.fetchRaw(queryBuilder.seriesRequest(batch));
            // Series are matched to sub-queries by position, so a short batch would shift every later one.
            if (batches.size() > 1 && fetched.size() != batch.size()) {
                throw new OpenAireQueryException("OpenAIRE stats-tool returned %d series for %d sub-queries"
                    .formatted(fetched.size(), batch.size()));
            }
            series.addAll(fetched);
        }
        return series;
    }

    /** Every OA licence status to fan out over; see {@link #resolveGroupValues}. */
    private List<OpenAireOaLicenseStatus> resolveOaLicenseStatusGroupValues(IndicatorExecutionPlan plan, List<String> groupByCodes) {
        return resolveGroupValues(plan, groupByCodes, OA_LICENSE_STATUS_DIMENSION,
            OpenAireOaLicenseStatus::fromCatalogCode, OpenAireOaLicenseStatus.values());
    }

    /** Every access mode to fan out over; see {@link #resolveGroupValues}. */
    private List<OpenAireAccessMode> resolveAccessModeGroupValues(IndicatorExecutionPlan plan, List<String> groupByCodes) {
        return resolveGroupValues(plan, groupByCodes, ACCESS_STATUS_DIMENSION,
            OpenAireAccessMode::fromCatalogCode, OpenAireAccessMode.values());
    }

    /**
     * The values of an enum-backed dimension to issue one sub-query each for: an EQ/IN filter
     * narrows to the filtered value(s); a groupBy on the dimension fans out over {@code allValues};
     * neither means a single unfiltered total, represented by one {@code null} element (the sub-query
     * then omits that dimension's leaves).
     */
    private static <T> List<T> resolveGroupValues(IndicatorExecutionPlan plan, List<String> groupByCodes, String dimensionCode,
                                                  Function<String, T> fromCatalogCode, T[] allValues) {
        List<String> filtered = plan.filterValues(dimensionCode);
        if (!filtered.isEmpty()) {
            return filtered.stream().map(fromCatalogCode).toList();
        }
        if (groupByCodes.contains(dimensionCode)) {
            return List.of(allValues);
        }
        return Collections.singletonList(null);
    }

    /**
     * EQ/IN return exactly the requested status(es) OR'd together; NOT_EQ/NOT_IN return every status
     * except the requested one(s) — so a single EQ value is that exact status's share, while
     * NOT_EQ/NOT_IN "OA" (or an explicit IN over the three non-open literals) is the full non-open
     * share. NOT_EQ and NOT_IN are equivalent here: the domain is a small fixed enum, so "not this
     * one value" and "not any of these values" both reduce to the same in-memory complement.
     */
    private List<OpenAireAccessMode> resolveNumeratorModes(IndicatorExecutionPlan plan) {
        ResolvedFilter filter = plan.requiredFilter(ACCESS_STATUS_DIMENSION);
        List<OpenAireAccessMode> requested = filter.values().stream()
            .map(value -> OpenAireAccessMode.fromCatalogCode(String.valueOf(value)))
            .toList();
        return switch (filter.operator()) {
            case EQ, IN -> requested;
            case NOT_EQ, NOT_IN -> Arrays.stream(OpenAireAccessMode.values())
                .filter(mode -> !requested.contains(mode))
                .toList();
            default -> throw new IllegalStateException(
                "Unexpected accessStatus operator on publications.access_status_share: " + filter.operator());
        };
    }

    /** No timeRange -> one synthetic "current year" period with no period dimension; otherwise one period per year in range. */
    private List<Period> resolvePeriods(IndicatorExecutionPlan plan) {
        if (plan.timeRange() == null) {
            return List.of(new Period(Year.now().getValue(), Map.of()));
        }
        List<Period> periods = new ArrayList<>();
        for (int year = plan.timeRange().from(); year <= plan.timeRange().to(); year++) {
            periods.add(new Period(year, Map.of(IndicatorResult.PERIOD_DIMENSION, String.valueOf(year))));
        }
        return periods;
    }

    private static YearRange yearsOf(List<Period> periods) {
        return new YearRange(periods.get(0).year(), periods.get(periods.size() - 1).year());
    }

    /** Parses one count cell; a missing, blank, or "null" cell means nothing was counted and yields 0. */
    private static long parseCountCell(String cell) {
        if (cell == null || cell.isBlank() || "null".equalsIgnoreCase(cell.trim())) {
            return 0L;
        }
        return Long.parseLong(cell.trim());
    }

    private record Period(int year, Map<String, Object> dimensions) {
    }

    /** One sub-query's counts, by year and then by breakdown values. */
    private record Counts(Map<Integer, Map<List<String>, Long>> byYear) {

        /**
         * Parses {@code [count, year, breakdown values...]} rows. A row of a year outside
         * {@code years} means the year filter was not applied, so it is an error.
         */
        static Counts of(List<List<String>> rows, YearRange years) {
            Map<Integer, Map<List<String>, Long>> byYear = new LinkedHashMap<>();
            for (List<String> row : rows) {
                int year = yearOf(row);
                if (!years.contains(year)) {
                    throw new OpenAireQueryException("OpenAIRE stats-tool returned year %d for the range %d-%d"
                        .formatted(year, years.from(), years.to()));
                }
                byYear.computeIfAbsent(year, y -> new LinkedHashMap<>())
                    .put(new ArrayList<>(row.subList(2, row.size())), parseCountCell(row.get(0)));
            }
            return new Counts(byYear);
        }

        private static int yearOf(List<String> row) {
            try {
                return Integer.parseInt(row.get(1).trim());
            } catch (IndexOutOfBoundsException | NullPointerException | NumberFormatException e) {
                throw new OpenAireQueryException("OpenAIRE stats-tool returned a row without a year: " + row, e);
            }
        }

        /** The count of {@code key} in {@code year}; 0 when the stats-tool returned no row for it. */
        long of(int year, List<String> key) {
            return byYear.getOrDefault(year, Map.of()).getOrDefault(key, 0L);
        }

        /** Every breakdown key seen in any year. */
        Set<List<String>> keys() {
            Set<List<String>> keys = new LinkedHashSet<>();
            byYear.values().forEach(counts -> keys.addAll(counts.keySet()));
            return keys;
        }
    }
}

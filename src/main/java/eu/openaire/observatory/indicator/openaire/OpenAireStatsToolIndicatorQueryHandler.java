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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Serves the indicators backed by the OpenAIRE stats-tool: access status shares (publications,
 * datasets), result counts (publications, datasets, software) and publication counts per OA licence
 * status.
 *
 * <p>Country is an optional filter (one or more countries) and groupBy on all of them; a query that
 * names no country covers those of the configured {@link GeographicScopeStrategy}.
 *
 * <p>Each sub-query covers every requested year and groups by year. A year or breakdown value
 * without a row counts 0, so a count has a value for every period and reported breakdown value; a
 * share is null where its denominator is 0.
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

    /** The dimensions a sub-query can group by. */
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
        return routes.execute(plan).withCoveredScope(scopeOf(plan).covered());
    }

    /**
     * The share of results with the filtered status among those of any {@link OpenAireAccessMode},
     * optionally by country. Counting every result instead would also take in those whose access mode
     * is none of the four.
     */
    private IndicatorResult queryAccessStatusShare(IndicatorExecutionPlan plan, String resultType) {
        YearRange years = yearsOf(plan);
        GeographicScope scope = scopeOf(plan);
        DimensionFilters filters = filtersOf(plan, scope);
        List<String> breakdown = breakdownOf(plan);

        List<Counts> counts = fetchCounts(
            Stream.of(resolveNumeratorModes(plan), List.of(OpenAireAccessMode.values()))
                .map(modes -> queryBuilder.resultCountSubQuery(
                    years, resultType, StatusFilter.anyOf(modes), filters, breakdown))
                .toList(), years, breakdown);
        Counts numerators = counts.get(0);
        Counts denominators = counts.get(1);
        List<List<String>> keys = breakdownKeys(List.of(denominators), breakdown, scope);

        List<IndicatorDataPoint> data = new ArrayList<>();
        for (int year : years.years()) {
            for (List<String> key : keys) {
                Map<String, Object> dimensions = new LinkedHashMap<>();
                putBreakdown(dimensions, breakdown, key);
                dimensions.putAll(periodOf(plan, year));
                data.add(new IndicatorDataPoint(
                    dimensions, RatioPercentage.of(numerators.of(year, key), denominators.of(year, key))));
            }
        }
        return IndicatorResults.of(plan, plan.resultDimensions(plan.groupByCodes()), data);
    }

    /**
     * The count of {@code resultType} results: one sub-query per status variant, each by year and the
     * plan's breakdown. A filter on a breakdown dimension narrows the values the breakdown reports.
     */
    private IndicatorResult queryResultCount(IndicatorExecutionPlan plan, String resultType) {
        YearRange years = yearsOf(plan);
        GeographicScope scope = scopeOf(plan);
        DimensionFilters filters = filtersOf(plan, scope);
        List<String> breakdown = breakdownOf(plan);
        List<Variant> variants = variantsOf(plan);

        List<Counts> counts = fetchCounts(variants.stream()
            .map(variant -> queryBuilder.resultCountSubQuery(years, resultType, variant.status(), filters, breakdown))
            .toList(), years, breakdown);
        List<List<String>> keys = breakdownKeys(counts, breakdown, scope);

        List<IndicatorDataPoint> data = new ArrayList<>();
        for (int year : years.years()) {
            for (int v = 0; v < variants.size(); v++) {
                for (List<String> key : keys) {
                    Map<String, Object> dimensions = new LinkedHashMap<>(variants.get(v).dimensions());
                    dimensions.putAll(periodOf(plan, year));
                    putBreakdown(dimensions, breakdown, key);
                    data.add(new IndicatorDataPoint(dimensions, counts.get(v).of(year, key)));
                }
            }
        }
        return IndicatorResults.of(plan, plan.resultDimensions(plan.groupByCodes()), data);
    }

    /**
     * The count of publications per OA licence status: one sub-query per status variant, always by
     * year and classification, optionally also by country.
     */
    private IndicatorResult queryOaLicenseStatusCount(IndicatorExecutionPlan plan) {
        YearRange years = yearsOf(plan);
        GeographicScope scope = scopeOf(plan);
        List<String> groupByCodes = plan.groupByCodes();
        List<String> breakdown = groupByCodes.contains(COUNTRY_DIMENSION)
            ? List.of(CLASSIFICATION_DIMENSION, COUNTRY_DIMENSION)
            : List.of(CLASSIFICATION_DIMENSION);
        List<Variant> variants = variantsOf(plan);

        List<Counts> counts = fetchCounts(variants.stream()
            .map(variant -> queryBuilder.oaLicenseStatusSubQuery(years, variant.status(), scope, breakdown))
            .toList(), years, breakdown);
        List<List<String>> keys = breakdownKeys(counts, breakdown, scope);

        List<IndicatorDataPoint> data = new ArrayList<>();
        for (int year : years.years()) {
            for (int v = 0; v < variants.size(); v++) {
                for (List<String> key : keys) {
                    Map<String, Object> dimensions = new LinkedHashMap<>(variants.get(v).dimensions());
                    putBreakdown(dimensions, breakdown, key);
                    dimensions.putAll(periodOf(plan, year));
                    data.add(new IndicatorDataPoint(dimensions, counts.get(v).of(year, key)));
                }
            }
        }

        List<String> dimensionKeys = new ArrayList<>();
        if (groupByCodes.contains(OA_LICENSE_STATUS_DIMENSION)) {
            dimensionKeys.add(OA_LICENSE_STATUS_DIMENSION);
        }
        dimensionKeys.addAll(breakdown);
        return IndicatorResults.of(plan, plan.resultDimensions(dimensionKeys), data);
    }

    /** The countries the plan's query covers: its country filter's, or the strategy's own when it has none. */
    private GeographicScope scopeOf(IndicatorExecutionPlan plan) {
        return scopes.scopeFor(plan.filterValues(COUNTRY_DIMENSION));
    }

    /** The plan's dimension filters, within {@code scope}. */
    private static DimensionFilters filtersOf(IndicatorExecutionPlan plan, GeographicScope scope) {
        return new DimensionFilters(scope,
            plan.filterValues(CLASSIFICATION_DIMENSION),
            plan.filterValues(FIELD_OF_SCIENCE_DIMENSION),
            flagLiterals(plan.filterValues(GOLD_OA_DIMENSION)),
            flagLiterals(plan.filterValues(GREEN_OA_DIMENSION)));
    }

    private static List<String> flagLiterals(List<String> catalogCodes) {
        return catalogCodes.stream().map(code -> OpenAireBooleanFlag.fromCatalogCode(code).openAireLiteral()).toList();
    }

    /** The plan's groupBy dimensions a sub-query groups by; the others are fanned out over sub-queries. */
    private static List<String> breakdownOf(IndicatorExecutionPlan plan) {
        return BREAKDOWN_DIMENSIONS.stream().filter(plan.groupByCodes()::contains).toList();
    }

    private static void putBreakdown(Map<String, Object> dimensions, List<String> breakdown, List<String> key) {
        for (int d = 0; d < breakdown.size(); d++) {
            dimensions.put(breakdown.get(d), key.get(d));
        }
    }

    /** The counts of each sub-query, in order. */
    private List<Counts> fetchCounts(List<ObjectNode> subQueries, YearRange years, List<String> breakdown) {
        return Counts.ofSeries(
            client.fetchRaw(queryBuilder.seriesRequest(subQueries)), subQueries.size(), years, breakdown.size());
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

    /**
     * The statuses to issue one sub-query each for: those of the plan's OA licence status or access
     * status filter or groupBy, or a single one counting every result when it uses neither.
     */
    private static List<Variant> variantsOf(IndicatorExecutionPlan plan) {
        List<Variant> byLicenseStatus = variantsBy(plan, OA_LICENSE_STATUS_DIMENSION,
            OpenAireOaLicenseStatus::fromCatalogCode, OpenAireOaLicenseStatus.values(), StatusFilter::of);
        if (!byLicenseStatus.isEmpty()) {
            return byLicenseStatus;
        }
        List<Variant> byAccessMode = variantsBy(plan, ACCESS_STATUS_DIMENSION,
            OpenAireAccessMode::fromCatalogCode, OpenAireAccessMode.values(), StatusFilter::of);
        return byAccessMode.isEmpty() ? List.of(new Variant(StatusFilter.ANY, Map.of())) : byAccessMode;
    }

    /**
     * One variant per member of a status dimension: the filtered ones, or all of them when the
     * dimension is only grouped by. None when the plan doesn't use it.
     */
    private static <T extends Enum<T>> List<Variant> variantsBy(
            IndicatorExecutionPlan plan, String dimensionCode, Function<String, T> fromCatalogCode, T[] allMembers,
            Function<T, StatusFilter> toFilter) {
        boolean grouped = plan.groupByCodes().contains(dimensionCode);
        List<T> members = plan.filterValues(dimensionCode).stream().map(fromCatalogCode).toList();
        if (members.isEmpty() && grouped) {
            members = List.of(allMembers);
        }
        return members.stream()
            .map(member -> new Variant(toFilter.apply(member), grouped ? Map.of(dimensionCode, member.name()) : Map.of()))
            .toList();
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
                "Unexpected accessStatus operator on " + plan.definition().code() + ": " + filter.operator());
        };
    }

    /** The years of the plan's time range, or the current year when it has none. */
    private static YearRange yearsOf(IndicatorExecutionPlan plan) {
        return plan.timeRange() == null
            ? YearRange.of(Year.now().getValue())
            : new YearRange(plan.timeRange().from(), plan.timeRange().to());
    }

    /** The period dimension of a point of {@code year}; none when the plan has no time range. */
    private static Map<String, Object> periodOf(IndicatorExecutionPlan plan, int year) {
        return plan.timeRange() == null ? Map.of() : Map.of(IndicatorResult.PERIOD_DIMENSION, String.valueOf(year));
    }

    /** One sub-query's status and the dimensions that name it in the result. */
    private record Variant(StatusFilter status, Map<String, Object> dimensions) {
    }
}

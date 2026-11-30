package eu.openaire.observatory.indicator.validation;

import eu.openaire.observatory.indicator.dimension.DimensionMemberProviderRegistry;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.DimensionValuePolicy;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.IndicatorDimensionBinding;
import eu.openaire.observatory.indicator.model.IndicatorSemanticType;
import eu.openaire.observatory.indicator.model.MissingPeriodHandling;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.plan.QuerySecurityScope;
import eu.openaire.observatory.indicator.plan.ResolvedDimension;
import eu.openaire.observatory.indicator.plan.ResolvedFilter;
import eu.openaire.observatory.indicator.plan.ResolvedTimeRange;
import eu.openaire.observatory.indicator.query.ComparisonMode;
import eu.openaire.observatory.indicator.query.IndicatorFilter;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import org.springframework.stereotype.Service;

import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Compiles a raw IndicatorQuery into a validated IndicatorExecutionPlan, checking it against the
 * indicator's own definition. Handlers only ever see the compiled plan, never the raw query.
 */
@Service
public class IndicatorQueryValidator {

    private static final int DEFAULT_LIMIT = 1000;
    private static final int EARLIEST_SUPPORTED_YEAR = 2015;
    private static final Set<FilterOperator> VALUE_CHECKABLE_OPERATORS =
        Set.of(FilterOperator.EQ, FilterOperator.NOT_EQ, FilterOperator.IN, FilterOperator.NOT_IN);

    private final IndicatorDefinitionLookup definitions;
    private final DimensionDefinitionLookup dimensions;
    private final IndicatorAuthorizationService authorization;
    private final DimensionMemberProviderRegistry memberProviders;

    public IndicatorQueryValidator(
            IndicatorDefinitionLookup definitions,
            DimensionDefinitionLookup dimensions,
            IndicatorAuthorizationService authorization,
            DimensionMemberProviderRegistry memberProviders) {
        this.definitions = definitions;
        this.dimensions = dimensions;
        this.authorization = authorization;
        this.memberProviders = memberProviders;
    }

    public IndicatorExecutionPlan compile(IndicatorQuery query, ActorContext actor) {
        IndicatorDefinition definition = definitions.getRequired(query.indicatorCode());

        if (!actor.hasAccess(definition.accessLevel())) {
            throw new IndicatorAccessDeniedException(definition.code());
        }

        QuerySecurityScope securityScope = authorization.authorize(actor, definition, query);

        validateFilterShapes(query.filters());
        List<ResolvedFilter> filters = query.filters().stream()
            .map(filter -> resolveFilter(definition, filter))
            .toList();

        requireMandatoryFilters(definition, filters);

        List<ResolvedDimension> groupBy = query.groupBy().stream()
            .peek(dimensionCode -> requireDimensionBinding(definition, dimensionCode, DimensionUsage.GROUP))
            .map(ResolvedDimension::new)
            .toList();

        requireGroupByForMultiValuedFilters(definition, filters, query.groupBy());
        rejectExclusiveDimensions(definition, filters, query.groupBy());
        rejectExclusiveGroupings(definition, query.groupBy());

        AggregationType aggregation = resolveAggregation(definition, query);

        ResolvedTimeRange timeRange = resolveTimeRange(definition, query);
        rejectZeroFillOfNonNumericValues(definition, aggregation, query);
        requireTimeScope(definition, query, timeRange);
        ComparisonMode comparisonMode = resolveComparisonMode(definition, query, timeRange);

        int limit = query.limit() != null ? query.limit() : DEFAULT_LIMIT;
        List<SeriesAggregationType> seriesAggregations = resolveSeriesAggregations(definition, aggregation, query, timeRange);

        return new IndicatorExecutionPlan(
            definition, aggregation, filters, groupBy, timeRange, comparisonMode, securityScope, limit,
            seriesAggregations
        );
    }

    /**
     * The requested aggregation, or the definition's default for the query's groupBy. With a
     * collapsed dimension, a query grouped by it must keep each member's value (NONE) and any other
     * query must aggregate the members (not NONE). {@link AggregationType#OVERALL} is never an
     * indicator query's aggregation.
     */
    private AggregationType resolveAggregation(IndicatorDefinition definition, IndicatorQuery query) {
        AggregationType aggregation = query.aggregation() != null
            ? query.aggregation()
            : definition.defaultAggregation(query.groupBy());

        if (aggregation == AggregationType.OVERALL) {
            throw new InvalidAggregationException(definition.code(), aggregation,
                "OVERALL is only an all-countries aggregation of a preset indicator");
        }
        if (definition.semanticType() != IndicatorSemanticType.RATIO
                && !definition.aggregationPolicy().allowedAggregations().contains(aggregation)) {
            throw new InvalidAggregationException(definition.code(), aggregation);
        }

        String collapsed = definition.aggregationPolicy().collapsedDimension();
        if (collapsed != null) {
            boolean grouped = query.groupBy().contains(collapsed);
            if (grouped && aggregation != AggregationType.NONE) {
                throw new InvalidAggregationException(definition.code(), aggregation,
                    "a query grouped by " + collapsed + " has nothing to aggregate");
            }
            if (!grouped && aggregation == AggregationType.NONE) {
                throw new InvalidAggregationException(definition.code(), aggregation,
                    "a query not grouped by " + collapsed + " must aggregate across it");
            }
        }

        return aggregation;
    }

    /** A requested ZERO_FILL would put a number into a series of non-numeric values. */
    private void rejectZeroFillOfNonNumericValues(
            IndicatorDefinition definition, AggregationType aggregation, IndicatorQuery query) {
        if (query.timeSeries() != null && query.timeSeries().missingPeriods() == MissingPeriodHandling.ZERO_FILL
                && !definition.resultShape(aggregation).numeric()) {
            throw new InvalidTimeRangeException(definition.code(),
                MissingPeriodHandling.ZERO_FILL + " is only allowed for numeric values");
        }
    }

    /**
     * Summary aggregation(s) across the whole time series — a different axis from the primary
     * {@code aggregation} (which collapses per-dimension values within a single period), so they are
     * checked against {@link IndicatorDefinition#seriesAggregations(AggregationType)} for the
     * resolved aggregation, not the aggregation policy. A query without a time range has no series
     * to summarize.
     */
    private List<SeriesAggregationType> resolveSeriesAggregations(IndicatorDefinition definition,
            AggregationType aggregation, IndicatorQuery query, ResolvedTimeRange timeRange) {
        List<SeriesAggregationType> allowed = definition.seriesAggregations(aggregation);
        for (SeriesAggregationType type : query.seriesAggregations()) {
            if (timeRange == null) {
                throw new InvalidSeriesAggregationException(definition.code(), type, "the query is not a time series");
            }
            if (!allowed.contains(type)) {
                throw new InvalidSeriesAggregationException(definition.code(), type, "allowed: " + allowed);
            }
        }
        return query.seriesAggregations();
    }

    /** Check the entire request before any member lookup, which may access a remote provider. */
    private void validateFilterShapes(List<IndicatorFilter> filters) {
        Set<String> seenDimensions = new HashSet<>();
        for (int index = 0; index < filters.size(); index++) {
            IndicatorFilter filter = filters.get(index);
            String label = "at index " + index;
            if (filter == null) {
                throw new InvalidFilterShapeException(label, "must not be null");
            }
            if (filter.dimension() == null || filter.dimension().isBlank()) {
                throw new InvalidFilterShapeException(label, "dimension must not be blank");
            }
            label = filter.dimension();
            if (!seenDimensions.add(label)) {
                throw new InvalidFilterShapeException(label, "dimension must occur only once");
            }
            if (filter.operator() == null) {
                throw new InvalidFilterShapeException(label, "operator must not be null");
            }
            if (filter.values() == null || filter.values().stream().anyMatch(Objects::isNull)) {
                throw new InvalidFilterShapeException(label, "values must be a non-null list without null elements");
            }
            int size = filter.values().size();
            boolean valid = switch (filter.operator()) {
                case EQ, NOT_EQ, GT, GTE, LT, LTE, CONTAINS, STARTS_WITH -> size == 1;
                case BETWEEN -> size == 2;
                case IN, NOT_IN -> size > 0;
                case IS_NULL, IS_NOT_NULL -> size == 0;
            };
            if (!valid) {
                String expected = switch (filter.operator()) {
                    case EQ, NOT_EQ, GT, GTE, LT, LTE, CONTAINS, STARTS_WITH -> "exactly one value";
                    case BETWEEN -> "exactly two values";
                    case IN, NOT_IN -> "at least one value";
                    case IS_NULL, IS_NOT_NULL -> "no values";
                };
                throw new InvalidFilterShapeException(label, filter.operator() + " requires " + expected);
            }
        }
    }

    private void requireGroupByForMultiValuedFilters(
            IndicatorDefinition definition, List<ResolvedFilter> filters, List<String> groupBy) {
        for (ResolvedFilter filter : filters) {
            if (filter.operator() != FilterOperator.IN || filter.values().size() < 2 || groupBy.contains(filter.dimensionCode())) {
                continue;
            }
            boolean required = definition.dimensionBindings().stream()
                .anyMatch(binding -> binding.dimensionCode().equals(filter.dimensionCode())
                    && binding.groupByRequiredForMultipleValues());
            if (required) {
                throw new InvalidFilterShapeException(filter.dimensionCode(),
                    "several values require grouping by " + filter.dimensionCode());
            }
        }
    }

    private ResolvedFilter resolveFilter(IndicatorDefinition definition, IndicatorFilter filter) {
        IndicatorDimensionBinding binding = requireDimensionBinding(definition, filter.dimension(), DimensionUsage.FILTER);

        var dimensionDefinition = dimensions.getRequired(filter.dimension());
        if (!binding.allowedOperators().contains(filter.operator())
                || !dimensionDefinition.supportedOperators().contains(filter.operator())) {
            throw new UnsupportedOperatorException(filter.dimension(), filter.operator());
        }

        boolean yearValued = dimensionDefinition.valuePolicy() == DimensionValuePolicy.YEAR;
        List<Object> values = yearValued ? normalizeYearValues(filter) : List.copyOf(filter.values());
        if (filter.operator() == FilterOperator.IN || filter.operator() == FilterOperator.NOT_IN) {
            values = values.stream().distinct().toList();
        }
        IndicatorFilter normalized = new IndicatorFilter(filter.dimension(), filter.operator(), values);
        if (!yearValued) {
            validateFilterValues(definition.code(), normalized);
        }
        requireAllowedMembers(definition, binding, normalized);

        return new ResolvedFilter(filter.dimension(), filter.operator(), values);
    }

    /**
     * Rejects filter values that aren't a real member of their dimension, for any dimension with a
     * registered {@code DimensionMemberProvider} — nothing to validate against otherwise.
     */
    private void validateFilterValues(String indicatorCode, IndicatorFilter filter) {
        if (!VALUE_CHECKABLE_OPERATORS.contains(filter.operator())) {
            return;
        }
        memberProviders.find(filter.dimension()).ifPresent(provider -> {
            Set<String> validCodes = provider.validCodes(indicatorCode);
            for (Object value : filter.values()) {
                if (!validCodes.contains(String.valueOf(value))) {
                    throw new InvalidFilterValueException(filter.dimension(), value);
                }
            }
        });
    }

    /** Rejects a filter value outside the binding's {@code allowedMembers}, when it declares any. */
    private void requireAllowedMembers(IndicatorDefinition definition, IndicatorDimensionBinding binding, IndicatorFilter filter) {
        if (binding.allowedMembers().isEmpty() || !VALUE_CHECKABLE_OPERATORS.contains(filter.operator())) {
            return;
        }
        for (Object value : filter.values()) {
            if (!binding.permits(String.valueOf(value))) {
                throw new InvalidFilterShapeException(filter.dimension(), "'%s' is not allowed for indicator %s; expected one of %s"
                    .formatted(value, definition.code(), binding.allowedMembers()));
            }
        }
    }

    /** Rejects a query that uses, as a filter or a groupBy, two dimensions a binding declares exclusive. */
    private void rejectExclusiveDimensions(IndicatorDefinition definition, List<ResolvedFilter> filters, List<String> groupBy) {
        Set<String> used = new HashSet<>(groupBy);
        filters.forEach(filter -> used.add(filter.dimensionCode()));
        for (IndicatorDimensionBinding binding : definition.dimensionBindings()) {
            if (!used.contains(binding.dimensionCode())) {
                continue;
            }
            for (String other : binding.exclusiveWith()) {
                if (used.contains(other)) {
                    throw new IndicatorValidationException(
                        binding.dimensionCode() + " and " + other + " cannot be combined for indicator " + definition.code());
                }
            }
        }
    }

    /** Rejects a query that groups by two dimensions a binding declares exclusive as groupings. */
    private void rejectExclusiveGroupings(IndicatorDefinition definition, List<String> groupBy) {
        for (IndicatorDimensionBinding binding : definition.dimensionBindings()) {
            if (!groupBy.contains(binding.dimensionCode())) {
                continue;
            }
            for (String other : binding.groupExclusiveWith()) {
                if (groupBy.contains(other)) {
                    throw new IndicatorValidationException("grouping by both " + binding.dimensionCode() + " and " + other
                        + " is not supported for indicator " + definition.code());
                }
            }
        }
    }

    /**
     * A {@link DimensionValuePolicy#YEAR} filter value is only checked for being a well-formed year
     * within the supported span. A non-integer or out-of-span value is a clean 400, so handlers
     * parsing it never see garbage.
     */
    private List<Object> normalizeYearValues(IndicatorFilter filter) {
        List<Object> normalized = new ArrayList<>();
        int currentYear = Year.now().getValue();
        for (Object value : filter.values()) {
            int year;
            try {
                year = Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException e) {
                throw new InvalidFilterValueException(filter.dimension(), value);
            }
            if (year < EARLIEST_SUPPORTED_YEAR || year > currentYear) {
                throw new InvalidFilterValueException(filter.dimension(), value);
            }
            normalized.add(Integer.toString(year));
        }
        return List.copyOf(normalized);
    }

    /**
     * An indicator that binds a {@link DimensionValuePolicy#YEAR} dimension as an <em>optional</em>
     * filter needs either a time series or a filter on that dimension: there is no "latest year"
     * default.
     */
    private void requireTimeScope(IndicatorDefinition definition, IndicatorQuery query, ResolvedTimeRange timeRange) {
        if (timeRange != null) {
            return;
        }
        for (IndicatorDimensionBinding binding : definition.dimensionBindings()) {
            if (binding.requiredFilter()
                    || dimensions.getRequired(binding.dimensionCode()).valuePolicy() != DimensionValuePolicy.YEAR) {
                continue;
            }
            boolean filtered = query.filters().stream().anyMatch(filter -> binding.dimensionCode().equals(filter.dimension()));
            if (!filtered) {
                throw new MissingTimeScopeException(definition.code());
            }
        }
    }

    private void requireMandatoryFilters(IndicatorDefinition definition, List<ResolvedFilter> filters) {
        for (IndicatorDimensionBinding binding : definition.dimensionBindings()) {
            if (!binding.requiredFilter()) {
                continue;
            }
            boolean present = filters.stream().anyMatch(filter -> filter.dimensionCode().equals(binding.dimensionCode()));
            if (!present) {
                throw new MissingRequiredFilterException(definition.code(), binding.dimensionCode());
            }
        }
    }

    private ResolvedTimeRange resolveTimeRange(IndicatorDefinition definition, IndicatorQuery query) {
        if (query.timeSeries() == null) {
            return null;
        }

        if (!definition.timePolicy().supported()) {
            throw new TimeSeriesNotSupportedException(definition.code());
        }

        var timeSeries = query.timeSeries();
        Integer from = timeSeries.from();
        Integer to = timeSeries.to();
        int currentYear = Year.now().getValue();
        if (from == null || to == null || from < EARLIEST_SUPPORTED_YEAR || from > to || to > currentYear) {
            throw new InvalidTimeRangeException(from, to, currentYear);
        }

        return new ResolvedTimeRange(
            from,
            to,
            timeSeries.missingPeriods() != null
                ? timeSeries.missingPeriods()
                : definition.timePolicy().missingPeriodHandling()
        );
    }

    private ComparisonMode resolveComparisonMode(IndicatorDefinition definition, IndicatorQuery query, ResolvedTimeRange timeRange) {
        if (query.comparisonMode() == null) {
            return null;
        }

        if (timeRange == null) {
            throw new ComparisonRequiresTimeSeriesException(definition.code());
        }
        if (timeRange.from() == timeRange.to()) {
            throw new InvalidComparisonRangeException(definition.code(), timeRange.from(), timeRange.to());
        }
        if (definition.semanticType() == IndicatorSemanticType.ATTRIBUTE || !definition.timePolicy().comparisonSupported()) {
            throw new ComparisonNotSupportedException(definition.code());
        }

        return query.comparisonMode();
    }

    private IndicatorDimensionBinding requireDimensionBinding(
            IndicatorDefinition definition, String dimensionCode, DimensionUsage usage) {
        IndicatorDimensionBinding binding = definition.binding(dimensionCode)
            .orElseThrow(() -> new UnsupportedDimensionException(definition.code(), dimensionCode));

        if (!binding.usages().contains(usage)) {
            throw new UnsupportedDimensionException(definition.code(), dimensionCode);
        }

        return binding;
    }
}

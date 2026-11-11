package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.IndicatorSemanticType;
import eu.openaire.observatory.indicator.query.ComparisonMode;
import eu.openaire.observatory.indicator.result.ComparisonValue;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.plan.ResolvedTimeRange;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a per-period IndicatorResult into period-over-period deltas, grouping by every dimension
 * except "period", so a multi-country result is diffed per country independently.
 * A pair whose endpoint is missing because it is listed in {@link IndicatorResult#exclusions()}
 * gets no delta, while one missing for any other reason gets an empty delta. The exclusions are kept as
 * they are and still name the source periods.
 */
@Service
public class ComparisonCalculator {

    public static final String FROM_PERIOD_DIMENSION = "fromPeriod";
    public static final String TO_PERIOD_DIMENSION = "toPeriod";

    public IndicatorResult compare(
            IndicatorResult result, ComparisonMode mode, ResolvedTimeRange timeRange, IndicatorSemanticType semanticType) {
        if (mode == null) {
            return result;
        }

        Map<Map<String, Object>, Map<String, IndicatorDataPoint>> byGroupThenPeriod = result.seriesByPeriod();

        List<IndicatorDataPoint> compared = new ArrayList<>();
        for (var group : byGroupThenPeriod.entrySet()) {
            Map<String, Object> groupKey = group.getKey();
            Map<String, IndicatorDataPoint> byPeriod = group.getValue();
            for (int[] pair : pairsFor(mode, timeRange)) {
                IndicatorDataPoint base = byPeriod.get(String.valueOf(pair[0]));
                IndicatorDataPoint target = byPeriod.get(String.valueOf(pair[1]));
                if ((base == null && result.isOmitted(groupKey, String.valueOf(pair[0])))
                    || (target == null && result.isOmitted(groupKey, String.valueOf(pair[1])))) {
                    continue;
                }
                Map<String, Object> dimensions = new LinkedHashMap<>(groupKey);
                dimensions.put(FROM_PERIOD_DIMENSION, String.valueOf(pair[0]));
                dimensions.put(TO_PERIOD_DIMENSION, String.valueOf(pair[1]));
                compared.add(new IndicatorDataPoint(dimensions, delta(base, target, semanticType)));
            }
        }

        List<String> dimensions = new ArrayList<>(result.dimensions());
        dimensions.remove(IndicatorResult.PERIOD_DIMENSION);
        dimensions.add(FROM_PERIOD_DIMENSION);
        dimensions.add(TO_PERIOD_DIMENSION);

        return result.withDimensionsAndData(dimensions, compared);
    }

    private List<int[]> pairsFor(ComparisonMode mode, ResolvedTimeRange timeRange) {
        List<int[]> pairs = new ArrayList<>();
        if (mode == ComparisonMode.TWO_POINT) {
            pairs.add(new int[] {timeRange.from(), timeRange.to()});
        } else {
            for (int year = timeRange.from(); year < timeRange.to(); year++) {
                pairs.add(new int[] {year, year + 1});
            }
        }
        return pairs;
    }

    /**
     * MEASURE -> {absolute diff, relative % change (null on zero baseline)}: a whole-number diff for
     * integral values, a one-decimal diff otherwise. Integral is decided by Java type: Long, Integer,
     * Short and Byte keep a Long diff, while a whole-valued Double or BigDecimal gets a one-decimal
     * diff. RATIO -> {null, point difference}.
     */
    private ComparisonValue delta(IndicatorDataPoint base, IndicatorDataPoint target, IndicatorSemanticType semanticType) {
        Object baseValue = base != null ? base.value() : null;
        Object targetValue = target != null ? target.value() : null;
        if (!(baseValue instanceof Number baseNumber) || !(targetValue instanceof Number targetNumber)) {
            return new ComparisonValue(null, null);
        }

        if (semanticType == IndicatorSemanticType.RATIO) {
            return new ComparisonValue(null, round(targetNumber.doubleValue() - baseNumber.doubleValue()));
        }

        if (isIntegral(baseNumber) && isIntegral(targetNumber)) {
            long baseCount = baseNumber.longValue();
            long targetCount = targetNumber.longValue();
            Double percent = baseCount == 0 ? null : round((targetCount - baseCount) / (double) baseCount * 100.0);
            return new ComparisonValue(targetCount - baseCount, percent);
        }
        double baseAmount = baseNumber.doubleValue();
        double targetAmount = targetNumber.doubleValue();
        Double percent = baseAmount == 0 ? null : round((targetAmount - baseAmount) / baseAmount * 100.0);
        return new ComparisonValue(round(targetAmount - baseAmount), percent);
    }

    private static boolean isIntegral(Number value) {
        return value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte;
    }

    /** Rounds to one decimal place. */
    private double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}

package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.handler.RatioPercentage;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns values into percentage shares over one dimension, {@code shareOf}: each value divided by the
 * total over every {@code shareOf} member that has the same other dimensions (period included).
 *
 * <p>The members of a group are those found in the input for it. A holder (a country, or the whole
 * scope) gets a share for every member or for none: it is left out of the whole group when it has no
 * numeric value for any member, or when its total is 0. So, per holder, the shares of a group add up
 * to 100.
 */
public final class ShareCalculator {

    private static final String WHOLE_SCOPE = "";

    private ShareCalculator() {
    }

    /**
     * {@code valuesByGroup} (group → holder → value, a null value meaning unknown) with each value
     * replaced by the holder's share; holders without a share are left out. Every group keeps its entry,
     * in the same order, even when no holder is left in it.
     */
    static Map<Map<String, Object>, Map<String, Number>> shares(
            Map<Map<String, Object>, Map<String, Number>> valuesByGroup, String shareOf) {
        Map<Map<String, Object>, List<Map<String, Object>>> membersByBase = new LinkedHashMap<>();
        Map<Map<String, Object>, Map<String, Number>> shares = new LinkedHashMap<>();
        for (Map<String, Object> group : valuesByGroup.keySet()) {
            Map<String, Object> base = new LinkedHashMap<>(group);
            base.remove(shareOf);
            membersByBase.computeIfAbsent(base, k -> new ArrayList<>()).add(group);
            shares.put(group, new LinkedHashMap<>());
        }
        membersByBase.values().forEach(members -> {
            Set<String> holders = new LinkedHashSet<>();
            members.forEach(member -> holders.addAll(valuesByGroup.get(member).keySet()));
            for (String holder : holders) {
                Double total = total(valuesByGroup, members, holder);
                if (total == null || total == 0) {
                    continue;
                }
                for (Map<String, Object> member : members) {
                    shares.get(member).put(holder,
                        RatioPercentage.of(valuesByGroup.get(member).get(holder).doubleValue(), total));
                }
            }
        });
        return shares;
    }

    /** {@code holder}'s sum over {@code members}; null when a member has no value for it. */
    private static Double total(Map<Map<String, Object>, Map<String, Number>> valuesByGroup,
                                List<Map<String, Object>> members, String holder) {
        double total = 0;
        for (Map<String, Object> member : members) {
            Number value = valuesByGroup.get(member).get(holder);
            if (value == null) {
                return null;
            }
            total += value.doubleValue();
        }
        return total;
    }

    /**
     * {@code points}, one per group of a single holder (such as a whole-scope result), each with its value
     * replaced by its share over {@code shareOf}; null where there is no share.
     */
    public static List<IndicatorDataPoint> shares(List<IndicatorDataPoint> points, String shareOf) {
        Map<Map<String, Object>, Map<String, Number>> valuesByGroup = new LinkedHashMap<>();
        for (IndicatorDataPoint point : points) {
            Map<String, Number> values = new LinkedHashMap<>();
            values.put(WHOLE_SCOPE, point.value() instanceof Number value ? value : null);
            valuesByGroup.put(point.dimensions(), values);
        }
        Map<Map<String, Object>, Map<String, Number>> shares = shares(valuesByGroup, shareOf);
        return points.stream()
            .map(point -> point.withValue(shares.get(point.dimensions()).get(WHOLE_SCOPE)))
            .toList();
    }
}

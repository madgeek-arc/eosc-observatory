package eu.openaire.observatory.indicator.openaire;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One sub-query's counts, by year and then by breakdown values. */
record Counts(Map<Integer, Map<List<String>, Long>> byYear) {

    private static final int YEAR_COLUMN = 1;
    private static final int FIRST_BREAKDOWN_COLUMN = 2;

    /**
     * The counts of each series of a response. Series are matched to sub-queries by position, so a
     * response with another number of series than {@code subQueryCount} is an error.
     */
    static List<Counts> ofSeries(
            List<List<List<String>>> series, int subQueryCount, YearRange years, int breakdownSize) {
        if (series.size() != subQueryCount) {
            throw new OpenAireQueryException("OpenAIRE stats-tool returned %d series for %d sub-queries"
                .formatted(series.size(), subQueryCount));
        }
        return series.stream().map(rows -> of(rows, years, breakdownSize)).toList();
    }

    /**
     * Parses {@code [count, year, breakdown values...]} rows. A row of a year outside {@code years}
     * means the year filter was not applied, so it is an error, as is a row of another width.
     */
    private static Counts of(List<List<String>> rows, YearRange years, int breakdownSize) {
        Map<Integer, Map<List<String>, Long>> byYear = new LinkedHashMap<>();
        for (List<String> row : rows) {
            if (row.size() != FIRST_BREAKDOWN_COLUMN + breakdownSize) {
                throw new OpenAireQueryException("OpenAIRE stats-tool returned a row of %d columns instead of %d: %s"
                    .formatted(row.size(), FIRST_BREAKDOWN_COLUMN + breakdownSize, row));
            }
            int year = yearOf(row);
            if (!years.contains(year)) {
                throw new OpenAireQueryException("OpenAIRE stats-tool returned year %d for the range %d-%d"
                    .formatted(year, years.from(), years.to()));
            }
            byYear.computeIfAbsent(year, y -> new LinkedHashMap<>())
                .put(new ArrayList<>(row.subList(FIRST_BREAKDOWN_COLUMN, row.size())), countOf(row));
        }
        return new Counts(byYear);
    }

    private static int yearOf(List<String> row) {
        try {
            return Integer.parseInt(row.get(YEAR_COLUMN).trim());
        } catch (NullPointerException | NumberFormatException e) {
            throw new OpenAireQueryException("OpenAIRE stats-tool returned a row without a year: " + row, e);
        }
    }

    /** A missing, blank, or "null" count cell means nothing was counted and yields 0. */
    private static long countOf(List<String> row) {
        String cell = row.get(0);
        if (cell == null || cell.isBlank() || "null".equalsIgnoreCase(cell.trim())) {
            return 0L;
        }
        try {
            return Long.parseLong(cell.trim());
        } catch (NumberFormatException e) {
            throw new OpenAireQueryException("OpenAIRE stats-tool returned a row without a count: " + row, e);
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

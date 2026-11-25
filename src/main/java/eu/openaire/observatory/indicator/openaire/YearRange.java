package eu.openaire.observatory.indicator.openaire;

import java.util.List;
import java.util.stream.IntStream;

/** An inclusive range of years. */
public record YearRange(int from, int to) {

    public YearRange {
        if (from > to) {
            throw new IllegalArgumentException("Year range starts at %d, after its end %d".formatted(from, to));
        }
    }

    /** The range holding only {@code year}. */
    public static YearRange of(int year) {
        return new YearRange(year, year);
    }

    /** Every year, in order. */
    public List<Integer> years() {
        return IntStream.rangeClosed(from, to).boxed().toList();
    }

    public boolean contains(int year) {
        return from <= year && year <= to;
    }
}

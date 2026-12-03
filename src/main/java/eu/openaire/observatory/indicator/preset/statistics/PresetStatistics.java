package eu.openaire.observatory.indicator.preset.statistics;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The statistics of a preset indicator's cell, independent of the country selection: at most one block
 * of each {@link StatisticsKind}, in that order. A kind is absent when not requested or when the cell
 * can't compute it.
 */
public record PresetStatistics(List<StatisticsBlock> statistics) {

    public PresetStatistics {
        statistics = List.copyOf(statistics);
    }

    public static PresetStatistics none() {
        return new PresetStatistics(List.of());
    }

    /** The given blocks, leaving out the nulls. */
    public static PresetStatistics of(StatisticsBlock... blocks) {
        return new PresetStatistics(Stream.of(blocks).filter(Objects::nonNull).toList());
    }

    /** The block of {@code kind}, if there is one. */
    public Optional<StatisticsBlock> block(StatisticsKind kind) {
        return statistics.stream().filter(block -> block.kind() == kind).findFirst();
    }
}

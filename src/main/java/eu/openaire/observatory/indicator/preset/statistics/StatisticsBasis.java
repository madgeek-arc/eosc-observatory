package eu.openaire.observatory.indicator.preset.statistics;

/** What a statistics block's values are of. */
public enum StatisticsBasis {
    /** The indicator's own values. */
    VALUE,
    /**
     * Percentage shares: each value divided by its holder's total over the cell's share dimension, or the
     * values as they are when they are shares already.
     */
    SHARE
}

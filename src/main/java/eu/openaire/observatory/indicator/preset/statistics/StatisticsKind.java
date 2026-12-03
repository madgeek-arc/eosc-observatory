package eu.openaire.observatory.indicator.preset.statistics;

/** What a statistics block describes, whatever method computed it. */
public enum StatisticsKind {
    /** The spread of the per-country values: AVG/MEDIAN/MIN/MAX, each country counting once. */
    ACROSS_COUNTRIES,
    /** The indicator's value over the countries taken together. */
    WHOLE_SCOPE
}

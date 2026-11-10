package eu.openaire.observatory.indicator.model;

/** How a filter value on a dimension is checked during validation. */
public enum DimensionValuePolicy {
    /** Checked against the members of the dimension's member provider, when it has one. */
    MEMBERS,
    /**
     * A calendar year: checked only for being a well-formed year within the supported span, and
     * normalized to its string form. Never checked against the members, so a year with no data
     * degrades to empty values downstream instead of being rejected. A query on an indicator that
     * binds such a dimension as an optional filter must pick its years, either with a time series
     * or with a filter on that dimension.
     */
    YEAR
}

package eu.openaire.observatory.indicator.model;

/**
 * How an indicator's yearly values relate to each other over time.
 *
 * <p>{@link #FLOW}: each year's value is an amount for that year alone (publications published,
 * money invested), so values of different years add up to a meaningful total.
 * {@link #STOCK}: each year's value is a level at that point in time (a share, a coverage, a count
 * of currently existing things), so adding years together is meaningless.
 */
public enum TemporalNature {
    FLOW,
    STOCK
}

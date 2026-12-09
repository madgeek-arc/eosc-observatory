package eu.openaire.observatory.indicator.handler;

/**
 * Numerator/denominator -> percentage-share, shared by every RATIO indicator's handler: null when
 * the denominator is zero (matching each definition's declared
 * {@code RatioPolicy(ZeroDenominatorHandling.NULL)}), otherwise the exact percentage, unrounded, so
 * aggregations over it carry no rounding error. Rounding for display is left to the client.
 */
public final class RatioPercentage {

    private RatioPercentage() {
    }

    public static Object of(long numerator, long denominator) {
        return denominator == 0 ? null : numerator * 100.0 / denominator;
    }

    public static Double of(double numerator, double denominator) {
        return denominator == 0 ? null : numerator * 100.0 / denominator;
    }
}

package eu.openaire.observatory.indicator.model;

/** The values an {@code oa.country_initiative_status} data point can carry. */
public final class InitiativeStatus {

    private InitiativeStatus() {
    }

    public static final String YES = "YES";
    public static final String NO = "NO";
    public static final String AWAITING_DATA = "AWAITING_DATA";
}

package eu.openaire.observatory.indicator.model;

/**
 * A country's answer to a national-initiative survey question, read from the raw survey value.
 * {@link #NO_DATA} covers a missing answer and any value other than Yes/No.
 */
public final class InitiativeStatus {

    private InitiativeStatus() {
    }

    public static final String YES = "YES";
    public static final String NO = "NO";
    public static final String NO_DATA = "NO_DATA";
}

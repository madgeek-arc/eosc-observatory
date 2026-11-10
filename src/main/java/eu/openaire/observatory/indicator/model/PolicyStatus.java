package eu.openaire.observatory.indicator.model;

/** The values an {@code oa.country_policy_status} data point can carry. */
public final class PolicyStatus {

    private PolicyStatus() {
    }

    public static final String MANDATORY = "Mandatory policy";
    public static final String NON_MANDATORY = "Policy but not mandatory";
    public static final String NO_POLICY = "No policy";
    public static final String AWAITING_DATA = "Awaiting data";
}

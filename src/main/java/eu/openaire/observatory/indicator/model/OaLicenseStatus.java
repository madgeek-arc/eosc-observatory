package eu.openaire.observatory.indicator.model;

/**
 * Members of the "oaLicenseStatus" dimension: open access split by licence, plus the non-open statuses.
 * The open-access statuses carry the group {@code OPEN_ACCESS}; the others are ungrouped.
 */
public enum OaLicenseStatus {
    OA_WITH_LICENSE("Open Access with licence", "OPEN_ACCESS"),
    OA_WITHOUT_LICENSE("Open Access without licence", "OPEN_ACCESS"),
    EMBARGOED("Embargoed"),
    RESTRICTED("Restricted"),
    CLOSED("Closed Access");

    private final String label;
    private final String group;

    OaLicenseStatus(String label) {
        this(label, null);
    }

    OaLicenseStatus(String label, String group) {
        this.label = label;
        this.group = group;
    }

    public String label() {
        return label;
    }

    /** The member group code, or {@code null} when ungrouped. */
    public String group() {
        return group;
    }
}

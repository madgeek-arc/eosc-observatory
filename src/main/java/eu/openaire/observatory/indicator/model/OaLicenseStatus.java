package eu.openaire.observatory.indicator.model;

/** Members of the "oaLicenseStatus" dimension: open access split by licence, plus the non-open statuses. */
public enum OaLicenseStatus {
    OA_WITH_LICENSE("Open Access with licence"),
    OA_WITHOUT_LICENSE("Open Access without licence"),
    EMBARGOED("Embargoed"),
    RESTRICTED("Restricted"),
    CLOSED("Closed Access");

    private final String label;

    OaLicenseStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

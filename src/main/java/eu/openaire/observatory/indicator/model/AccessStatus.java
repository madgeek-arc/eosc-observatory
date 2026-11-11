package eu.openaire.observatory.indicator.model;

/** Members of the "accessStatus" dimension. OA is the open status; the others are non-open. */
public enum AccessStatus {
    OA("Open Access"),
    CLOSED("Closed Access"),
    EMBARGOED("Embargoed"),
    RESTRICTED("Restricted");

    private final String label;

    AccessStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

package eu.openaire.observatory.indicator.model;

/** Members of a Yes/No dimension such as "goldOA" or "greenOA". */
public enum BooleanFlag {
    YES("Yes"),
    NO("No");

    private final String label;

    BooleanFlag(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

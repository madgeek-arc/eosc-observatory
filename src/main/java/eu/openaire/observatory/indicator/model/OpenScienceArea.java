package eu.openaire.observatory.indicator.model;

import java.util.List;
import java.util.stream.Stream;

/**
 * The Open Science topic areas of the national survey. Each area is an investmentArea member, and
 * each (area, {@link InitiativeKind}) pair an initiativeType member.
 */
public enum OpenScienceArea {

    OA_PUBLICATION("Open Access Publications"),
    FAIR_DATA("FAIR Data"),
    DATA_MANAGEMENT("Data Management"),
    OPEN_DATA("Open Data"),
    SOFTWARE("Open Software"),
    SERVICES("Services"),
    REPOSITORIES_CONNECT("Connecting repositories to EOSC"),
    DATA_STEWARDSHIP("Data Stewardship"),
    REPOSITORIES_PRESERVATION("Long-term Data Preservation"),
    TRAINING("Skills / Training"),
    ASSESSMENT("Incentives / Rewards for OS"),
    CITIZEN_SCIENCE("Citizen Science");

    /** The kinds of national initiative the survey asks about for every area. */
    public enum InitiativeKind {
        POLICY("Policy on %s"),
        FINANCIAL_STRATEGY("Financial Strategy on %s"),
        MONITORING_INITIATIVE("National Monitoring on %s");

        private final String labelPattern;

        InitiativeKind(String labelPattern) {
            this.labelPattern = labelPattern;
        }
    }

    /**
     * Initiative type of the specific policy on immediate open access to publications, a sub-question
     * of the open access publications policy that has no counterpart in the other areas.
     */
    public static final String IMMEDIATE_OA_POLICY = "IMMEDIATE_OA_POLICY";

    private final String label;

    OpenScienceArea(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** The initiativeType member code of this area's initiative, e.g. {@code OPEN_DATA_POLICY}. */
    public String initiativeType(InitiativeKind kind) {
        return name() + "_" + kind.name();
    }

    public String initiativeTypeLabel(InitiativeKind kind) {
//        return kind.labelPattern.formatted(label);
        return label;
    }

    /** The initiativeType member codes of one kind across every area, in area order. */
    public static List<String> initiativeTypes(InitiativeKind kind) {
        return Stream.of(values()).map(area -> area.initiativeType(kind)).toList();
    }
}

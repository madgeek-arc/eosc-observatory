package eu.openaire.observatory.indicator.result;

/** Why something could not be collected, or could not be used, for a period. */
public enum ExclusionReason {

    /** The survey question behind the value is paused in that period's survey. */
    QUESTION_PAUSED,

    /** The member has a value but no weight, so a weighted aggregate was computed without it. */
    WEIGHT_MISSING
}

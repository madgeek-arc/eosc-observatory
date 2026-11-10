package eu.openaire.observatory.indicator.handler;

/** The handler keys a catalog definition's {@code executionBinding().handlerKey()} may route to. */
public final class HandlerKeys {

    private HandlerKeys() {
    }

    public static final String OPENAIRE_STATS_TOOL = "openaire-stats-tool";
    public static final String SURVEY_STATS_TOOL = "survey-stats-tool";
    public static final String LOCAL_REGISTRY = "local-registry";
}

package eu.openaire.observatory.indicator.result;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The members a query's values cover, as its handler reports them: a description (e.g. "41 countries",
 * "every responding country") and, when the handler knows it, how many members that is.
 */
public record CoveredScope(
    String description,
    @JsonInclude(JsonInclude.Include.NON_NULL) Integer memberCount
) {
}

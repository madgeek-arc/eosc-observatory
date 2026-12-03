package eu.openaire.observatory.indicator.result;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/** {@code coveredScope} is what the handler reports its query covered; null when it reports nothing. */
public record QueryExecutionMetadata(
    Instant generatedAt,
    boolean partial,
    @JsonInclude(JsonInclude.Include.NON_NULL) CoveredScope coveredScope
) {
    public QueryExecutionMetadata(Instant generatedAt, boolean partial) {
        this(generatedAt, partial, null);
    }

    public QueryExecutionMetadata withCoveredScope(CoveredScope coveredScope) {
        return new QueryExecutionMetadata(generatedAt, partial, coveredScope);
    }
}

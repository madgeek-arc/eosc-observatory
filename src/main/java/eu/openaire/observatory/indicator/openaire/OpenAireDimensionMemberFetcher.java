package eu.openaire.observatory.indicator.openaire;

import com.fasterxml.jackson.databind.node.ObjectNode;
import eu.openaire.observatory.indicator.dimension.DimensionMember;
import eu.openaire.observatory.indicator.dimension.DimensionMembers;
import eu.openaire.observatory.service.CacheService;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Year;
import java.util.List;

/**
 * The distinct values of an OpenAIRE breakdown field, read by grouping one recent year's results by it
 * and cached for a day. One year stands in for the full vocabulary: the stats-tool times out without a
 * year filter.
 */
@Component
public class OpenAireDimensionMemberFetcher {

    private static final Duration CACHE_TTL = Duration.ofDays(1);

    private final OpenAireQueryBuilder queryBuilder;
    private final OpenAireStatsToolClient client;
    private final GeographicScopeStrategy scopes;
    private final CacheService<String, DimensionMembers> cache;

    public OpenAireDimensionMemberFetcher(
            OpenAireQueryBuilder queryBuilder, OpenAireStatsToolClient client, GeographicScopeStrategy scopes,
            CacheService<String, DimensionMembers> cache) {
        this.queryBuilder = queryBuilder;
        this.client = client;
        this.scopes = scopes;
        this.cache = cache;
    }

    DimensionMembers fetchCached(String cacheKey, String groupDimensionCode, String resultType) {
        DimensionMembers cached = cache.fetch(cacheKey);
        if (cached != null) {
            return cached;
        }
        DimensionMembers fetched = fetchLive(groupDimensionCode, resultType);
        cache.save(cacheKey, fetched, CACHE_TTL);
        return fetched;
    }

    /** The members seen in the most recent complete year; the current one is still accumulating results. */
    private DimensionMembers fetchLive(String groupDimensionCode, String resultType) {
        YearRange years = YearRange.of(Year.now().getValue() - 1);
        List<String> breakdown = List.of(groupDimensionCode);
        ObjectNode subQuery = queryBuilder.resultCountSubQuery(
            years, resultType, StatusFilter.ANY, DimensionFilters.of(scopes.scopeFor(List.of())), breakdown);
        Counts counts = Counts.ofSeries(
            client.fetchRaw(queryBuilder.seriesRequest(List.of(subQuery))), 1, years, breakdown.size()).get(0);
        return new DimensionMembers(counts.keys().stream()
            .map(key -> new DimensionMember(key.get(0), key.get(0)))
            .toList());
    }
}

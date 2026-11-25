package eu.openaire.observatory.indicator.openaire;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Pure, network-free builder for OpenAIRE's stats-tool DSL requests (the "raw?json="
 * shape), translating the query-DSL already proven working in observatory-ui's
 * explore-queries.ts (OAPublicationVSClosed) into Java. Every sub-query counts the results of a
 * {@link GeographicScope} for each year of a {@link YearRange}, for one entity type (publication,
 * dataset or software); an optional access-mode filter narrows it further. It groups by year, and
 * returns no row for a year without results.
 *
 * <p>Each sub-query's {@code op:"AND"} conditions are folded into a single {@code groupFilters}
 * block ({@link #foldAndBlocks}) to keep the generated {@code raw?json=} URL short; {@code OR}
 * blocks stay separate top-level blocks.
 */
@Component
public class OpenAireQueryBuilder {

    private static final String ENTITY = "result";
    private static final String PROFILE = "openaire_stats";
    /** Stats-tool profile behind observatory-ui's distributionOfOAPublications — confirmed live, distinct from PROFILE above. */
    private static final String EUROPE_MONITOR_PROFILE = "europe_monitor";
    public static final String RESULT_TYPE_PUBLICATION = "publication";
    public static final String RESULT_TYPE_DATASET = "dataset";
    public static final String RESULT_TYPE_SOFTWARE = "software";
    private static final String YEAR_FIELD = "result.year";
    private static final String COUNTRY_GROUP_FIELD = "result.organization.country";
    /** The output types counted per OA licence status. */
    private static final List<String> OA_LICENSE_STATUS_CLASSIFICATIONS =
        List.of("Article", "Book", "Conference object", "Part of book or chapter of book");
    /**
     * The longest encoded {@code json} parameter put in one request. The stats-tool answers a
     * 64,000-character URL and rejects a 66,000-character one.
     */
    static final int MAX_ENCODED_REQUEST_LENGTH = 60_000;
    private static final String UNLIMITED = "0";

    /** OpenAIRE stats-tool field path for each groupable breakdown dimension — confirmed live: country/classification/fieldOfScience groupBy all return `[count, year, value]` rows. */
    private static final Map<String, String> GROUP_FIELD_BY_DIMENSION = Map.of(
        IndicatorCodes.COUNTRY_DIMENSION, COUNTRY_GROUP_FIELD,
        IndicatorCodes.CLASSIFICATION_DIMENSION, "result.classification",
        IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION, "result.result_fos.lvl1"
    );

    private final ObjectMapper objectMapper;

    public OpenAireQueryBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * One sub-query: the publication count of {@code scope}'s countries for each year,
     * optionally filtered by access mode. Zero/null accessModes means no filter on that field at
     * all; more than one value ORs them together (e.g. "every non-open status").
     */
    public ObjectNode publicationCountSubQuery(YearRange years, List<OpenAireAccessMode> accessModes, GeographicScope scope) {
        return resultCountSubQuery(years, accessModes, DimensionFilters.of(scope), RESULT_TYPE_PUBLICATION);
    }

    /** Same as {@link #publicationCountSubQuery}, generalized to any entity type (publication or dataset) and its filters. */
    public ObjectNode resultCountSubQuery(
            YearRange years, List<OpenAireAccessMode> accessModes, DimensionFilters filters, String resultType) {
        return resultCountSubQuery(years, accessModes, null, filters, resultType);
    }

    /** As above, additionally requiring {@code licenseField} = "1" when non-null (the OA with/without licence split). */
    public ObjectNode resultCountSubQuery(
            YearRange years, List<OpenAireAccessMode> accessModes, String licenseField, DimensionFilters filters, String resultType) {
        ObjectNode query = objectMapper.createObjectNode();
        query.putArray("parameters");
        addSelect(query);

        ArrayNode filterArray = objectMapper.createArrayNode();
        commonFilters(filterArray, years, accessModes, licenseField, resultType, filters.scope());
        addDimensionFilters(filterArray, filters);
        query.set("filters", foldAndBlocks(filterArray));

        query.put("entity", ENTITY);
        query.put("profile", PROFILE);
        query.put("limit", UNLIMITED);

        ObjectNode wrapper = objectMapper.createObjectNode();
        wrapper.set("query", query);
        return wrapper;
    }

    /**
     * Same scope as {@link #publicationCountSubQuery}, but groups by country instead of filtering to
     * one — a single sub-query returns one row per country (confirmed live against the real endpoint:
     * `[["33","2023","AD"],["2143","2023","AL"],...]`, `[count, year, countryCode]`), matching observatory-ui's
     * OAAndTotalPublicationsPerCountry query. Avoids issuing one sub-query per country.
     */
    public ObjectNode publicationCountByCountrySubQuery(YearRange years, List<OpenAireAccessMode> accessModes, GeographicScope scope) {
        return resultCountByGroupSubQuery(
            years, accessModes, RESULT_TYPE_PUBLICATION, IndicatorCodes.COUNTRY_DIMENSION, DimensionFilters.of(scope));
    }

    /**
     * Same as {@link #publicationCountByCountrySubQuery}, generalized to any entity type, any
     * groupable breakdown dimension (country/classification/fieldOfScience — see
     * {@link #GROUP_FIELD_BY_DIMENSION}), plus any combination of the 3 filterable dimensions for
     * combining a breakdown with a narrower scope (confirmed live: country-filtered
     * fieldOfScience/classification groupBy, and classification-filtered country groupBy, both work).
     */
    public ObjectNode resultCountByGroupSubQuery(
            YearRange years, List<OpenAireAccessMode> accessModes, String resultType,
            String groupDimensionCode, DimensionFilters filters) {
        return resultCountByGroupSubQuery(years, accessModes, null, resultType, groupDimensionCode, filters);
    }

    /** As above, additionally requiring {@code licenseField} = "1" when non-null (the OA with/without licence split). */
    public ObjectNode resultCountByGroupSubQuery(
            YearRange years, List<OpenAireAccessMode> accessModes, String licenseField, String resultType,
            String groupDimensionCode, DimensionFilters filters) {
        ObjectNode query = objectMapper.createObjectNode();
        query.putArray("parameters");
        addSelect(query, GROUP_FIELD_BY_DIMENSION.get(groupDimensionCode));

        ArrayNode filterArray = objectMapper.createArrayNode();
        commonFilters(filterArray, years, accessModes, licenseField, resultType, filters.scope());
        addDimensionFilters(filterArray, filters);
        query.set("filters", foldAndBlocks(filterArray));

        query.put("entity", ENTITY);
        query.put("profile", PROFILE);
        query.put("limit", UNLIMITED);

        ObjectNode wrapper = objectMapper.createObjectNode();
        wrapper.set("query", query);
        return wrapper;
    }

    /** The AND-filters every sub-query shares: optional access-mode and licence flag, result type, geographic scope, year. */
    private void commonFilters(
            ArrayNode filters, YearRange years, List<OpenAireAccessMode> accessModes, String licenseField, String resultType,
            GeographicScope scope) {
        if (accessModes != null && !accessModes.isEmpty()) {
            filters.add(accessModeFilter(accessModes));
        }
        if (licenseField != null) {
            filters.add(groupFilter(licenseField, "=", "1"));
        }
        filters.add(groupFilter("result.type", "=", resultType));
        addGeographicScope(filters, scope);
        addYearRange(filters, years);
    }

    /** Selects the result count grouped by year, then by each of {@code groupFields}: rows are {@code [count, year, group values...]}. */
    private void addSelect(ObjectNode query, String... groupFields) {
        ArrayNode select = query.putArray("select");
        select.addObject().put("field", ENTITY).put("aggregate", "count");
        addGroup(select, YEAR_FIELD);
        for (String groupField : groupFields) {
            addGroup(select, groupField);
        }
    }

    private void addGroup(ArrayNode select, String field) {
        ObjectNode group = select.addObject();
        group.put("field", field);
        group.putNull("aggregate");
    }

    /**
     * Adds an AND-block listing every year of the range. The stats tool ignores a leaf whose operator
     * it doesn't know ({@code gte}/{@code lte} included) and then counts every year.
     */
    private void addYearRange(ArrayNode filters, YearRange years) {
        filters.add(anyOfFilter(YEAR_FIELD, years.years().stream().map(String::valueOf).toList()));
    }

    /** Adds an AND-block for the scope's continent and one for its countries, whichever are set. */
    private void addGeographicScope(ArrayNode filters, GeographicScope scope) {
        if (scope.continent() != null) {
            filters.add(groupFilter("result.organization.country.continent", "=", scope.continent()));
        }
        if (!scope.countryCodes().isEmpty()) {
            filters.add(countryFilter(scope.countryCodes()));
        }
    }

    /** Adds one AND-block per non-empty dimension filter (matching any of its values). */
    private void addDimensionFilters(ArrayNode filterArray, DimensionFilters filters) {
        if (!filters.classificationCodes().isEmpty()) {
            filterArray.add(classificationFilter(filters.classificationCodes()));
        }
        if (!filters.fieldOfScienceCodes().isEmpty()) {
            filterArray.add(fieldOfScienceFilter(filters.fieldOfScienceCodes()));
        }
        if (!filters.goldOaLiterals().isEmpty()) {
            filterArray.add(anyOfFilter("result.gold_oa", filters.goldOaLiterals()));
        }
        if (!filters.greenOaLiterals().isEmpty()) {
            filterArray.add(anyOfFilter("result.green_oa", filters.greenOaLiterals()));
        }
    }

    /**
     * Folds every {@code op:"AND"} block of a freshly built filter array into a single trailing AND
     * block. Semantically identical — the stats-tool AND-combines top-level filter blocks (confirmed
     * live in this repo: one combined {@code groupFilters} block and two separate top-level blocks
     * return identical results, see the {@code country} {@code NOT_IN} note in
     * {@code indicator/README.md}) — but it collapses the 4-8 single-leaf AND blocks every sub-query
     * carries (access mode, result type, geographic scope, year, dimension filters) into one, shrinking
     * the {@code raw?json=} URL by ~13% so wider year ranges stay under the upstream request-line
     * limit.
     */
    private ArrayNode foldAndBlocks(ArrayNode builtFilters) {
        ArrayNode folded = objectMapper.createArrayNode();
        ObjectNode andBlock = objectMapper.createObjectNode();
        ArrayNode andLeaves = andBlock.putArray("groupFilters");
        for (JsonNode block : builtFilters) {
            block.path("groupFilters").forEach(andLeaves::add);
        }
        if (!andLeaves.isEmpty()) {
            andBlock.put("op", "AND");
            folded.add(andBlock);
        }
        return folded;
    }

    /**
     * One sub-query for publications.oa_license_status_count: the publication count of
     * {@code scope}'s countries for each year, for one OA/license status, grouped by year and classification (narrowed to
     * {@link #OA_LICENSE_STATUS_CLASSIFICATIONS}), optionally also grouped by country — confirmed live against the europe_monitor
     * profile, including the two-select-group-field shape (returns {@code [count, year,
     * classification, country]} rows rather than {@code [count, year, classification]}), via a real {@code raw?json=} call.
     *
     * <p>{@code status} may be {@code null} — the denominator ("all four output types, any access
     * mode") sub-query the share views need: then the {@code result.access mode} and license-flag
     * filters are omitted and the query counts every publication of those output types.
     */
    public ObjectNode oaLicenseStatusSubQuery(
            YearRange years, OpenAireOaLicenseStatus status, GeographicScope scope, boolean groupByCountry) {
        ObjectNode query = objectMapper.createObjectNode();
        query.putArray("parameters");
        String classificationField = GROUP_FIELD_BY_DIMENSION.get(IndicatorCodes.CLASSIFICATION_DIMENSION);
        if (groupByCountry) {
            addSelect(query, classificationField, COUNTRY_GROUP_FIELD);
        } else {
            addSelect(query, classificationField);
        }

        ArrayNode filterArray = objectMapper.createArrayNode();
        filterArray.add(inFilter(GROUP_FIELD_BY_DIMENSION.get(IndicatorCodes.CLASSIFICATION_DIMENSION), OA_LICENSE_STATUS_CLASSIFICATIONS));
        filterArray.add(groupFilter("result.type", "=", RESULT_TYPE_PUBLICATION));
        if (status != null) {
            filterArray.add(groupFilter("result.access mode", "=", status.accessMode().openAireLiteral()));
            if (status.licenseField() != null) {
                filterArray.add(groupFilter(status.licenseField(), "=", "1"));
            }
        }
        addGeographicScope(filterArray, scope);
        addYearRange(filterArray, years);
        query.set("filters", foldAndBlocks(filterArray));

        query.put("entity", ENTITY);
        query.put("profile", EUROPE_MONITOR_PROFILE);
        query.put("limit", UNLIMITED);

        ObjectNode wrapper = objectMapper.createObjectNode();
        wrapper.set("query", query);
        return wrapper;
    }

    /** Wraps N sub-queries (each from publicationCountSubQuery or publicationCountByCountrySubQuery) into one raw?json= request body, index-aligned with the response. */
    public String seriesRequest(List<ObjectNode> subQueries) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("verbose", false);
        ArrayNode series = root.putArray("series");
        subQueries.forEach(series::add);
        return root.toString();
    }

    /**
     * {@code subQueries} in order, split into the fewest consecutive groups whose
     * {@link #seriesRequest} stays within {@link #MAX_ENCODED_REQUEST_LENGTH}. A single sub-query
     * longer than that gets a group of its own.
     */
    public List<List<ObjectNode>> requestBatches(List<ObjectNode> subQueries) {
        int envelope = encodedLength(seriesRequest(List.of()));
        int separator = encodedLength(",");
        List<List<ObjectNode>> batches = new ArrayList<>();
        List<ObjectNode> batch = new ArrayList<>();
        int length = envelope;
        for (ObjectNode subQuery : subQueries) {
            int added = encodedLength(subQuery.toString()) + separator;
            if (!batch.isEmpty() && length + added > MAX_ENCODED_REQUEST_LENGTH) {
                batches.add(batch);
                batch = new ArrayList<>();
                length = envelope;
            }
            batch.add(subQuery);
            length += added;
        }
        if (!batch.isEmpty()) {
            batches.add(batch);
        }
        return batches;
    }

    private static int encodedLength(String json) {
        return URLEncoder.encode(json, StandardCharsets.UTF_8).length();
    }

    /** Single-literal AND-block, e.g. {"groupFilters":[{"field":...,"values":[value]}],"op":"AND"}. */
    private ObjectNode groupFilter(String field, String type, String value) {
        return leafBlock(field, type, List.of(value));
    }

    /** Any of the given access modes. */
    private ObjectNode accessModeFilter(List<OpenAireAccessMode> accessModes) {
        return anyOfFilter("result.access mode", accessModes.stream().map(OpenAireAccessMode::openAireLiteral).toList());
    }

    /**
     * One {@code in} leaf carrying every country code in its {@code values} (e.g. "France or
     * Germany"); a result with organizations in several of them is counted once. It is not split into
     * an OR block of single-value leaves: the stats tool ignores such a block when the query also
     * groups by country, returning every country. A stats tool that doesn't know an operator ignores
     * the leaf instead of failing, so one without {@code in} would count every country in the world.
     */
    private ObjectNode countryFilter(List<String> countryCodes) {
        return inFilter("result.organization.country.code", countryCodes);
    }

    /** Any of the given classifications. The field is also the one the classification breakdown groups by. */
    private ObjectNode classificationFilter(List<String> classifications) {
        return anyOfFilter(GROUP_FIELD_BY_DIMENSION.get(IndicatorCodes.CLASSIFICATION_DIMENSION), classifications);
    }

    /** Any of the given fields of science. The field is also the one the field-of-science breakdown groups by. */
    private ObjectNode fieldOfScienceFilter(List<String> fieldsOfScience) {
        return anyOfFilter(GROUP_FIELD_BY_DIMENSION.get(IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION), fieldsOfScience);
    }

    /** One {@code =} leaf for a single value, one {@code in} leaf for several. */
    private ObjectNode anyOfFilter(String field, List<String> values) {
        return values.size() == 1 ? groupFilter(field, "=", values.get(0)) : inFilter(field, values);
    }

    /** An AND-block of one {@code in} leaf carrying every value. */
    private ObjectNode inFilter(String field, List<String> values) {
        return leafBlock(field, "in", values);
    }

    private ObjectNode leafBlock(String field, String type, List<String> values) {
        ObjectNode block = objectMapper.createObjectNode();
        ObjectNode leaf = block.putArray("groupFilters").addObject();
        leaf.put("field", field);
        leaf.put("type", type);
        ArrayNode leafValues = leaf.putArray("values");
        values.forEach(leafValues::add);
        block.put("op", "AND");
        return block;
    }
}

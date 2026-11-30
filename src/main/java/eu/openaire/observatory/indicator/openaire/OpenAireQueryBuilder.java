package eu.openaire.observatory.indicator.openaire;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Pure, network-free builder for OpenAIRE's stats-tool DSL requests (the "raw?json=" shape). Every
 * sub-query counts the results of a {@link GeographicScope} for each year of a {@link YearRange}, and
 * groups by year and then by its breakdown dimensions: rows are {@code [count, year, breakdown
 * values...]}, with no row where there are no results.
 *
 * <p>A sub-query's conditions are the leaves of a single {@code op:"AND"} block. The stats tool
 * ignores a leaf whose operator it doesn't know (a result set that is too wide, not an error).
 */
@Component
public class OpenAireQueryBuilder {

    private static final String ENTITY = "result";
    private static final String PROFILE = "openaire_stats";
    private static final String EUROPE_MONITOR_PROFILE = "europe_monitor";
    public static final String RESULT_TYPE_PUBLICATION = "publication";
    public static final String RESULT_TYPE_DATASET = "dataset";
    public static final String RESULT_TYPE_SOFTWARE = "software";
    private static final String YEAR_FIELD = "result.year";
    private static final String CLASSIFICATION_FIELD = "result.classification";
    private static final String FIELD_OF_SCIENCE_FIELD = "result.result_fos.lvl1";
    /** The output types counted per OA licence status. */
    private static final List<String> OA_LICENSE_STATUS_CLASSIFICATIONS =
        List.of("Article", "Book", "Conference object", "Part of book or chapter of book");
    private static final String UNLIMITED = "0";

    /** Stats-tool field path of each breakdown dimension. */
    private static final Map<String, String> GROUP_FIELD_BY_DIMENSION = Map.of(
        IndicatorCodes.COUNTRY_DIMENSION, "result.organization.country",
        IndicatorCodes.CLASSIFICATION_DIMENSION, CLASSIFICATION_FIELD,
        IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION, FIELD_OF_SCIENCE_FIELD
    );

    private final ObjectMapper objectMapper;

    public OpenAireQueryBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * One sub-query: the count of {@code resultType} results with {@code status} that match
     * {@code filters}, by year and {@code breakdown} dimensions. A dimension may be both filtered and
     * in the breakdown.
     */
    public ObjectNode resultCountSubQuery(
            YearRange years, String resultType, StatusFilter status, DimensionFilters filters, List<String> breakdown) {
        ArrayNode leaves = objectMapper.createArrayNode();
        addStatus(leaves, status);
        addResultType(leaves, resultType);
        addGeographicScope(leaves, filters.scope());
        addYears(leaves, years);
        addAnyOf(leaves, CLASSIFICATION_FIELD, filters.classificationCodes());
        addAnyOf(leaves, FIELD_OF_SCIENCE_FIELD, filters.fieldOfScienceCodes());
        addAnyOf(leaves, "result.gold_oa", filters.goldOaLiterals());
        addAnyOf(leaves, "result.green_oa", filters.greenOaLiterals());
        return subQuery(PROFILE, leaves, breakdown);
    }

    /**
     * One sub-query against the europe_monitor profile: the count of {@code scope}'s publications
     * with {@code status}, of the {@link #OA_LICENSE_STATUS_CLASSIFICATIONS} output types, by year
     * and {@code breakdown} dimensions.
     */
    public ObjectNode oaLicenseStatusSubQuery(
            YearRange years, StatusFilter status, GeographicScope scope, List<String> breakdown) {
        ArrayNode leaves = objectMapper.createArrayNode();
        addAnyOf(leaves, CLASSIFICATION_FIELD, OA_LICENSE_STATUS_CLASSIFICATIONS);
        addResultType(leaves, RESULT_TYPE_PUBLICATION);
        addStatus(leaves, status);
        addGeographicScope(leaves, scope);
        addYears(leaves, years);
        return subQuery(EUROPE_MONITOR_PROFILE, leaves, breakdown);
    }

    /** Wraps sub-queries into one raw?json= request body, index-aligned with the response. */
    public String seriesRequest(List<ObjectNode> subQueries) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("verbose", false);
        ArrayNode series = root.putArray("series");
        subQueries.forEach(series::add);
        return root.toString();
    }

    private ObjectNode subQuery(String profile, ArrayNode leaves, List<String> breakdown) {
        ObjectNode wrapper = objectMapper.createObjectNode();
        ObjectNode query = wrapper.putObject("query");
        query.putArray("parameters");

        ArrayNode select = query.putArray("select");
        select.addObject().put("field", ENTITY).put("aggregate", "count");
        addGroup(select, YEAR_FIELD);
        breakdown.forEach(dimensionCode -> addGroup(select, GROUP_FIELD_BY_DIMENSION.get(dimensionCode)));

        ObjectNode block = query.putArray("filters").addObject();
        block.set("groupFilters", leaves);
        block.put("op", "AND");

        query.put("entity", ENTITY);
        query.put("profile", profile);
        query.put("limit", UNLIMITED);
        return wrapper;
    }

    private static void addGroup(ArrayNode select, String field) {
        select.addObject().put("field", field).putNull("aggregate");
    }

    private static void addStatus(ArrayNode leaves, StatusFilter status) {
        addAnyOf(leaves, "result.access mode",
            status.accessModes().stream().map(OpenAireAccessMode::openAireLiteral).toList());
        if (status.licenseField() != null) {
            addAnyOf(leaves, status.licenseField(), List.of("1"));
        }
    }

    private static void addResultType(ArrayNode leaves, String resultType) {
        addAnyOf(leaves, "result.type", List.of(resultType));
    }

    /**
     * Adds the scope's continent and its countries, whichever are set. A result with organizations in
     * several of the countries is counted once, or once per country when grouped by it.
     */
    private static void addGeographicScope(ArrayNode leaves, GeographicScope scope) {
        if (scope.continent() != null) {
            addAnyOf(leaves, "result.organization.country.continent", List.of(scope.continent()));
        }
        if (!scope.countryCodes().isEmpty()) {
            addLeaf(leaves, "result.organization.country.code", "in", scope.countryCodes());
        }
    }

    /** Lists every year of the range. */
    private static void addYears(ArrayNode leaves, YearRange years) {
        addAnyOf(leaves, YEAR_FIELD, years.years().stream().map(String::valueOf).toList());
    }

    /** One {@code =} leaf for a single value, one {@code in} leaf for several, none for no values. */
    private static void addAnyOf(ArrayNode leaves, String field, List<String> values) {
        List<String> distinct = canonical(values);
        if (!distinct.isEmpty()) {
            addLeaf(leaves, field, distinct.size() == 1 ? "=" : "in", distinct);
        }
    }

    /**
     * Adds a leaf with {@code values} sorted and without duplicates, so one logical query always produces
     * the same request body and hits the stats-tool's response cache whatever order the values came in.
     */
    private static void addLeaf(ArrayNode leaves, String field, String operator, List<String> values) {
        ArrayNode leafValues = leaves.addObject().put("field", field).put("type", operator).putArray("values");
        canonical(values).forEach(leafValues::add);
    }

    private static List<String> canonical(List<String> values) {
        return values.stream().distinct().sorted().toList();
    }
}

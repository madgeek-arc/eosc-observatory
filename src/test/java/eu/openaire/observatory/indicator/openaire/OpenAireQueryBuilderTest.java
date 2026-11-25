package eu.openaire.observatory.indicator.openaire;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pure, network-free: asserts the DSL shape built for OpenAIRE's stats-tool "raw?json=" endpoint
 * matches the field names/values confirmed against observatory-ui's OAPublicationVSClosed query
 * (access-mode filtering) and coutry-pages.queries.ts (the result.organization.country.code country filter).
 *
 * <p>Every condition a sub-query carries is folded into one {@code op:"AND"} {@code groupFilters}
 * block ({@link OpenAireQueryBuilder#foldAndBlocks}); several values of one field are a single
 * {@code in} leaf. The helpers below look leaves up <em>across all blocks</em>.
 */
class OpenAireQueryBuilderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private static final GeographicScope EUROPE = GeographicScope.europe(List.of());

    private final OpenAireQueryBuilder builder = new OpenAireQueryBuilder(objectMapper);

    @Test
    void publicationCountSubQueryWithSingleAccessModeFilter() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.CLOSED), EUROPE);

        JsonNode query = subQuery.path("query");
        assertThat(query.path("entity").asText()).isEqualTo("result");
        assertThat(query.path("profile").asText()).isEqualTo("openaire_stats");
        assertThat(query.path("select").get(0).path("field").asText()).isEqualTo("result");
        assertThat(query.path("select").get(0).path("aggregate").asText()).isEqualTo("count");

        List<JsonNode> filters = toList(query.path("filters"));
        // Single access mode is an AND condition, so it folds in with type/continent/year.
        assertThat(filters).hasSize(1);
        assertThat(opForField(filters, "result.access mode")).isEqualTo("AND");
        assertThat(leafValues(filters, "result.access mode")).containsExactly("Closed Access");
        assertThat(leafValues(filters, "result.type")).containsExactly("publication");
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
        assertThat(leafValues(filters, "result.year")).containsExactly("2023");
    }

    @Test
    void publicationCountSubQueryWithMultipleAccessModesPutsThemInOneLeaf() {
        ObjectNode subQuery = builder.publicationCountSubQuery(
            YearRange.of(2023), List.of(OpenAireAccessMode.CLOSED, OpenAireAccessMode.EMBARGOED, OpenAireAccessMode.RESTRICTED), EUROPE
        );

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).containsOnlyOnce("result.access mode");
        assertThat(allLeafValues(filters, "result.access mode"))
            .containsExactly("Closed Access", "Embargo", "Restricted");
        assertThat(subQuery.toString()).contains("{\"field\":\"result.access mode\",\"type\":\"in\",");
    }

    @Test
    void publicationCountSubQueryWithoutAccessModeOmitsThatFilter() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(), EUROPE);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        assertThat(fieldsPresent(filters)).doesNotContain("result.access mode");
    }

    @Test
    void publicationCountSubQueryWithCountryCodeAddsCountryFilter() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(), GeographicScope.europe(List.of("GR")));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        // Single country is an AND condition too — one folded block.
        assertThat(filters).hasSize(1);
        assertThat(opForField(filters, "result.organization.country.code")).isEqualTo("AND");
        assertThat(leafValues(filters, "result.organization.country.code")).containsExactly("GR");
        // Country given still keeps the continent scope — narrowing, not replacing it.
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
    }

    @Test
    void publicationCountSubQueryWithMultipleCountryCodesPutsThemInOneLeaf() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(), GeographicScope.europe(List.of("GR", "DE")));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(opForField(filters, "result.organization.country.code")).isEqualTo("AND");
        assertThat(allLeafValues(filters, "result.organization.country.code")).containsExactly("GR", "DE");
        assertThat(filters).noneMatch(block -> "OR".equals(block.path("op").asText()));
    }

    @Test
    void aCountryListScopeFiltersByCountryWithoutAContinent() {
        GeographicScope scope = GeographicScope.countries(List.of("GR", "GE"));

        for (ObjectNode subQuery : List.of(
                builder.resultCountSubQuery(YearRange.of(2023), List.of(), DimensionFilters.of(scope), "software"),
                builder.resultCountByGroupSubQuery(YearRange.of(2023), List.of(), "software",
                    IndicatorCodes.COUNTRY_DIMENSION, DimensionFilters.of(scope)),
                builder.oaLicenseStatusSubQuery(YearRange.of(2023), OpenAireOaLicenseStatus.CLOSED, scope, true))) {
            List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
            assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.continent");
            assertThat(allLeafValues(filters, "result.organization.country.code")).containsExactly("GR", "GE");
            assertThat(opForField(filters, "result.organization.country.code")).isEqualTo("AND");
        }
    }

    @Test
    void theCountryLeafUsesTheInOperator() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(), GeographicScope.countries(List.of("GR")));

        assertThat(subQuery.toString())
            .contains("{\"field\":\"result.organization.country.code\",\"type\":\"in\",\"values\":[\"GR\"]}");
    }

    @Test
    void everySubQueryGroupsByYearFirstAndListsEveryYearOfTheRange() {
        YearRange years = new YearRange(2021, 2024);
        for (ObjectNode subQuery : List.of(
                builder.resultCountSubQuery(years, List.of(), DimensionFilters.of(EUROPE), "software"),
                builder.resultCountByGroupSubQuery(years, List.of(), "software",
                    IndicatorCodes.COUNTRY_DIMENSION, DimensionFilters.of(EUROPE)),
                builder.oaLicenseStatusSubQuery(years, OpenAireOaLicenseStatus.CLOSED, EUROPE, true))) {
            JsonNode group = subQuery.path("query").path("select").get(1);
            assertThat(group.path("field").asText()).isEqualTo("result.year");
            assertThat(group.path("aggregate").isNull()).isTrue();
            assertThat(subQuery.path("query").path("limit").asText()).isEqualTo("0");
            assertThat(subQuery.toString())
                .contains("{\"field\":\"result.year\",\"type\":\"in\",\"values\":[\"2021\",\"2022\",\"2023\",\"2024\"]}")
                .doesNotContain(">=").doesNotContain("<=");
        }
    }

    @Test
    void aSingleYearIsFilteredWithOneEqualityLeaf() {
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2023), List.of(), DimensionFilters.of(EUROPE), "software");

        assertThat(subQuery.toString())
            .contains("{\"field\":\"result.year\",\"type\":\"=\",\"values\":[\"2023\"]}")
            .doesNotContain(">=").doesNotContain("<=");
        assertThat(subQuery.path("query").path("select").get(1).path("field").asText()).isEqualTo("result.year");
    }

    @Test
    void aLongerRangeLengthensTheSubQueryOnlyByItsYears() {
        int shortLength = builder.oaLicenseStatusSubQuery(new YearRange(2023, 2024), OpenAireOaLicenseStatus.CLOSED, EUROPE, true).toString().length();
        int longLength = builder.oaLicenseStatusSubQuery(new YearRange(2015, 2024), OpenAireOaLicenseStatus.CLOSED, EUROPE, true).toString().length();

        // Eight more years of the form ,"2015"
        assertThat(longLength - shortLength).isEqualTo(8 * 7);
    }

    @Test
    void requestBatchesKeepsAShortRequestWhole() {
        List<ObjectNode> subQueries = List.of(
            builder.publicationCountSubQuery(YearRange.of(2022), List.of(), EUROPE),
            builder.publicationCountSubQuery(YearRange.of(2023), List.of(), EUROPE));

        assertThat(builder.requestBatches(subQueries)).containsExactly(subQueries);
        assertThat(builder.requestBatches(List.of())).isEmpty();
    }

    @Test
    void requestBatchesSplitsALongRequestInOrderWithinTheLimit() {
        List<ObjectNode> subQueries = IntStream.range(0, 300)
            .mapToObj(i -> builder.publicationCountSubQuery(YearRange.of(1900 + i), List.of(), EUROPE))
            .toList();

        List<List<ObjectNode>> batches = builder.requestBatches(subQueries);

        assertThat(batches).hasSizeGreaterThan(1);
        assertThat(batches.stream().flatMap(List::stream).toList()).isEqualTo(subQueries);
        assertThat(batches).allSatisfy(batch -> assertThat(
            URLEncoder.encode(builder.seriesRequest(batch), StandardCharsets.UTF_8).length())
            .isLessThanOrEqualTo(OpenAireQueryBuilder.MAX_ENCODED_REQUEST_LENGTH));
    }

    @Test
    void publicationCountSubQueryWithoutCountryCodeOmitsCountryFilter() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(), EUROPE);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
    }

    @Test
    void publicationCountSubQueryWithEmptyCountryListOmitsCountryFilter() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(), GeographicScope.europe(List.of()));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
    }

    @Test
    void publicationCountByCountrySubQueryGroupsByCountryInsteadOfFiltering() {
        ObjectNode subQuery = builder.publicationCountByCountrySubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.OA), EUROPE);

        JsonNode query = subQuery.path("query");
        assertThat(query.path("limit").asText()).isEqualTo("0");

        List<JsonNode> select = toList(query.path("select"));
        assertThat(select).hasSize(3);
        assertThat(select.get(0).path("field").asText()).isEqualTo("result");
        assertThat(select.get(0).path("aggregate").asText()).isEqualTo("count");
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.organization.country");
        assertThat(select.get(2).path("aggregate").isNull()).isTrue();

        List<JsonNode> filters = toList(query.path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
        assertThat(leafValues(filters, "result.access mode")).containsExactly("Open Access");
        assertThat(leafValues(filters, "result.type")).containsExactly("publication");
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
        assertThat(leafValues(filters, "result.year")).containsExactly("2023");
    }

    @Test
    void publicationCountByCountrySubQueryWithoutAccessModeOmitsThatFilter() {
        ObjectNode subQuery = builder.publicationCountByCountrySubQuery(YearRange.of(2023), List.of(), EUROPE);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        assertThat(fieldsPresent(filters)).doesNotContain("result.access mode");
    }

    @Test
    void seriesRequestWrapsSubQueriesInOrder() throws JsonProcessingException {
        ObjectNode first = builder.publicationCountSubQuery(YearRange.of(2021), List.of(OpenAireAccessMode.OA), EUROPE);
        ObjectNode second = builder.publicationCountSubQuery(YearRange.of(2021), List.of(), EUROPE);

        String json = builder.seriesRequest(List.of(first, second));

        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("verbose").asBoolean()).isFalse();
        assertThat(root.path("series").size()).isEqualTo(2);
        assertThat(root.path("series").get(0)).isEqualTo(first);
        assertThat(root.path("series").get(1)).isEqualTo(second);
    }

    @Test
    void publicationCountSubQueryFoldsEveryAndConditionIntoOneBlock() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.OA), EUROPE);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        assertThat(filters.get(0).path("op").asText()).isEqualTo("AND");
        assertThat(fieldsInBlock(filters.get(0))).containsExactlyInAnyOrder(
            "result.access mode", "result.type", "result.organization.country.continent", "result.year");
    }

    @Test
    void severalValuesOfAnyFieldAreOneInLeafInTheSingleAndBlock() {
        var filters = new DimensionFilters(EUROPE, List.of("Article", "Book"),
            List.of("01 natural sciences", "05 social sciences"), List.of(), List.of());
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2023),
            List.of(OpenAireAccessMode.CLOSED, OpenAireAccessMode.EMBARGOED), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> blocks = toList(subQuery.path("query").path("filters"));
        assertThat(blocks).hasSize(1);
        assertThat(blocks.get(0).path("op").asText()).isEqualTo("AND");
        assertThat(fieldsInBlock(blocks.get(0))).containsExactlyInAnyOrder("result.access mode", "result.type",
            "result.organization.country.continent", "result.year", "result.classification", "result.result_fos.lvl1");
        assertThat(allLeafValues(blocks, "result.access mode")).containsExactly("Closed Access", "Embargo");
        assertThat(allLeafValues(blocks, "result.classification")).containsExactly("Article", "Book");
        assertThat(allLeafValues(blocks, "result.result_fos.lvl1")).containsExactly("01 natural sciences", "05 social sciences");
        assertThat(subQuery.toString()).doesNotContain("\"op\":\"OR\"").doesNotContain("contains");
    }

    @Test
    void aSingleValueIsAnEqualityLeaf() {
        ObjectNode subQuery = builder.publicationCountSubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.OA), EUROPE);

        assertThat(subQuery.toString()).contains("{\"field\":\"result.access mode\",\"type\":\"=\",\"values\":[\"Open Access\"]}");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"dataset", "software"})
    void resultCountSubQueryFiltersByTheGivenResultType(String resultType) {
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2023), List.of(), DimensionFilters.of(EUROPE), resultType);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.type")).containsExactly(resultType);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"dataset", "software"})
    void resultCountByGroupSubQueryFiltersByTheGivenResultType(String resultType) {
        ObjectNode subQuery = builder.resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), resultType, IndicatorCodes.CLASSIFICATION_DIMENSION, DimensionFilters.of(EUROPE));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.type")).containsExactly(resultType);
    }

    @Test
    void resultCountByGroupSubQueryGroupsByClassificationField() {
        ObjectNode subQuery = builder.resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.CLASSIFICATION_DIMENSION, DimensionFilters.of(EUROPE));

        JsonNode query = subQuery.path("query");
        List<JsonNode> select = toList(query.path("select"));
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.classification");
        assertThat(select.get(2).path("aggregate").isNull()).isTrue();
    }

    @Test
    void resultCountByGroupSubQueryGroupsByFieldOfScienceField() {
        ObjectNode subQuery = builder.resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION, DimensionFilters.of(EUROPE));

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.result_fos.lvl1");
    }

    @Test
    void resultCountByGroupSubQueryCombinesANonCountryBreakdownWithACountryFilter() {
        ObjectNode subQuery = builder.resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION,
            IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION, DimensionFilters.of(GeographicScope.europe(List.of("GR"))));

        JsonNode query = subQuery.path("query");
        assertThat(query.path("select").get(2).path("field").asText()).isEqualTo("result.result_fos.lvl1");

        List<JsonNode> filters = toList(query.path("filters"));
        assertThat(leafValues(filters, "result.organization.country.code")).containsExactly("GR");
        // The Europe continent scope still applies alongside the narrower country filter.
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
    }

    @Test
    void resultCountByGroupSubQueryWithoutCountryCodesOmitsCountryFilter() {
        ObjectNode subQuery = builder.resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.CLASSIFICATION_DIMENSION, DimensionFilters.of(EUROPE));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
    }

    @Test
    void resultCountSubQueryWithClassificationFilterUsesTheSameFieldAsItsGroupBreakdown() {
        var filters = new DimensionFilters(EUROPE, List.of("Article"), List.of(), List.of(), List.of());
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2023), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(opForField(resultFilters, "result.classification")).isEqualTo("AND");
        assertThat(leafValues(resultFilters, "result.classification")).containsExactly("Article");
    }

    @Test
    void resultCountSubQueryWithMultipleClassificationsPutsThemInOneLeaf() {
        var filters = new DimensionFilters(EUROPE, List.of("Article", "Book"), List.of(), List.of(), List.of());
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2023), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(resultFilters)).containsOnlyOnce("result.classification");
        assertThat(allLeafValues(resultFilters, "result.classification")).containsExactly("Article", "Book");
    }

    @Test
    void resultCountSubQueryWithFieldOfScienceFilterUsesTheSameFieldAsItsGroupBreakdown() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of("01 natural sciences"), List.of(), List.of());
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2023), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(resultFilters, "result.result_fos.lvl1")).containsExactly("01 natural sciences");
    }

    @Test
    void resultCountByGroupSubQueryCombinesAClassificationFilterWithACountryGroupBreakdown() {
        var filters = new DimensionFilters(EUROPE, List.of("Article"), List.of(), List.of(), List.of());
        ObjectNode subQuery = builder.resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.COUNTRY_DIMENSION, filters);

        JsonNode query = subQuery.path("query");
        assertThat(query.path("select").get(2).path("field").asText()).isEqualTo("result.organization.country");

        List<JsonNode> resultFilters = toList(query.path("filters"));
        assertThat(leafValues(resultFilters, "result.classification")).containsExactly("Article");
    }

    @Test
    void resultCountSubQueryWithGoldOaFilterAddsGoldOaField() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of(), List.of("1"), List.of());
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2022), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(resultFilters, "result.gold_oa")).containsExactly("1");
        assertThat(fieldsPresent(resultFilters)).doesNotContain("result.green_oa");
    }

    @Test
    void resultCountSubQueryWithGreenOaFilterAddsGreenOaField() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of(), List.of(), List.of("1"));
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2022), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(resultFilters, "result.green_oa")).containsExactly("1");
        assertThat(fieldsPresent(resultFilters)).doesNotContain("result.gold_oa");
    }

    @Test
    void resultCountSubQueryFoldsGoldAndGreenOaIntoTheSharedAndBlock() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of(), List.of("1"), List.of("1"));
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2022), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        // Both gold_oa and green_oa are AND conditions — they land in the one shared AND block.
        assertThat(resultFilters).hasSize(1);
        assertThat(resultFilters.get(0).path("op").asText()).isEqualTo("AND");
        assertThat(opForField(resultFilters, "result.gold_oa")).isEqualTo("AND");
        assertThat(opForField(resultFilters, "result.green_oa")).isEqualTo("AND");
        assertThat(leafValues(resultFilters, "result.gold_oa")).containsExactly("1");
        assertThat(leafValues(resultFilters, "result.green_oa")).containsExactly("1");
    }

    @Test
    void resultCountSubQueryWithoutGoldOrGreenOaOmitsBothFilters() {
        ObjectNode subQuery = builder.resultCountSubQuery(YearRange.of(2022), List.of(), DimensionFilters.of(EUROPE), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(resultFilters)).doesNotContain("result.gold_oa", "result.green_oa");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(OpenAireOaLicenseStatus.class)
    void oaLicenseStatusSubQueryUsesTheEuropeMonitorProfile(OpenAireOaLicenseStatus status) {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), status, EUROPE, false);

        assertThat(subQuery.path("query").path("profile").asText()).isEqualTo("europe_monitor");
        assertThat(subQuery.path("query").path("limit").asText()).isEqualTo("0");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(OpenAireOaLicenseStatus.class)
    void oaLicenseStatusSubQueryFiltersByTheStatusAccessMode(OpenAireOaLicenseStatus status) {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), status, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.access mode")).containsExactly(status.accessMode().openAireLiteral());
        assertThat(leafValues(filters, "result.type")).containsExactly("publication");
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
        assertThat(leafValues(filters, "result.year")).containsExactly("2022");
    }

    @Test
    void oaLicenseStatusSubQueryForWithLicenseAddsTheLicenseFlagFilter() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.OA_WITH_LICENSE, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.indi_result_oa_with_license.oa_with_license")).containsExactly("1");
    }

    @Test
    void oaLicenseStatusSubQueryForWithoutLicenseAddsTheOtherLicenseFlagFilter() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.OA_WITHOUT_LICENSE, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.indi_result_oa_without_license.oa_without_license")).containsExactly("1");
    }

    @Test
    void oaLicenseStatusSubQueryForClosedOmitsAnyLicenseFlagFilter() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters))
            .doesNotContain("result.indi_result_oa_with_license.oa_with_license")
            .doesNotContain("result.indi_result_oa_without_license.oa_without_license");
    }

    @Test
    void oaLicenseStatusSubQueryWithNullStatusOmitsTheAccessModeAndLicenceLeaves() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), null, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters))
            .doesNotContain("result.access mode",
                "result.indi_result_oa_with_license.oa_with_license",
                "result.indi_result_oa_without_license.oa_without_license");
        // still the output types + entity type + Europe + year scope
        assertThat(allLeafValues(filters, "result.classification"))
            .containsExactly("Article", "Book", "Conference object", "Part of book or chapter of book");
        assertThat(leafValues(filters, "result.year")).containsExactly("2022");
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
    }

    @Test
    void oaLicenseStatusSubQueryNarrowsClassificationToFourOutputTypesInOneLeaf() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(allLeafValues(filters, "result.classification"))
            .containsExactly("Article", "Book", "Conference object", "Part of book or chapter of book");
        assertThat(subQuery.toString()).doesNotContain("contains");
        assertThat(subQuery.toString()).contains("{\"field\":\"result.classification\",\"type\":\"in\",");
    }

    @Test
    void oaLicenseStatusSubQueryFoldsEveryConditionIntoOneAndBlock() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        JsonNode andBlock = filters.get(0);
        assertThat(andBlock.path("op").asText()).isEqualTo("AND");
        assertThat(fieldsInBlock(andBlock)).containsExactlyInAnyOrder(
            "result.classification", "result.type", "result.access mode", "result.organization.country.continent", "result.year");
    }

    @Test
    void oaLicenseStatusSubQueryGroupsByClassificationField() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.classification");
        assertThat(select.get(2).path("aggregate").isNull()).isTrue();
    }

    @Test
    void oaLicenseStatusSubQueryWithCountryCodesAddsCountryFilter() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, GeographicScope.europe(List.of("GR", "DE")), false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(opForField(filters, "result.organization.country.code")).isEqualTo("AND");
        assertThat(allLeafValues(filters, "result.organization.country.code")).containsExactly("GR", "DE");
        // Country given still keeps the continent scope — narrowing, not replacing it.
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
    }

    @Test
    void oaLicenseStatusSubQueryWithoutCountryCodesOmitsCountryFilter() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
    }

    /**
     * Confirmed live against the real europe_monitor endpoint: a second simultaneous select-group
     * field (classification + country) is accepted and returns {@code [count, classification,
     * country]} rows, e.g. {@code {"data":[[["346231","Article"],...` becomes
     * {@code [["2","Article","AD"],["177","Article","AL"],...]}.
     */
    @Test
    void oaLicenseStatusSubQueryWithGroupByCountryAddsASecondSelectGroupField() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, true);

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select).hasSize(4);
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.classification");
        assertThat(select.get(3).path("field").asText()).isEqualTo("result.organization.country");
        assertThat(select.get(3).path("aggregate").isNull()).isTrue();
    }

    @Test
    void oaLicenseStatusSubQueryWithoutGroupByCountryOmitsTheSecondSelectGroupField() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select).hasSize(3);
    }

    private List<JsonNode> toList(JsonNode arrayNode) {
        return StreamSupport.stream(arrayNode.spliterator(), false).toList();
    }

    /** Every leaf {@code field} across every filter block. */
    private List<String> fieldsPresent(List<JsonNode> filters) {
        return filters.stream()
            .flatMap(block -> toList(block.path("groupFilters")).stream())
            .map(leaf -> leaf.path("field").asText())
            .toList();
    }

    /** The {@code field}s of the leaves within one block. */
    private List<String> fieldsInBlock(JsonNode block) {
        return toList(block.path("groupFilters")).stream()
            .map(leaf -> leaf.path("field").asText())
            .toList();
    }

    /** The one block whose leaves include the given field. */
    private JsonNode blockContaining(List<JsonNode> filters, String field) {
        return filters.stream()
            .filter(block -> fieldsInBlock(block).contains(field))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no filter block carries a leaf for " + field));
    }

    /** {@code op} of the block carrying the given field. */
    private String opForField(List<JsonNode> filters, String field) {
        return blockContaining(filters, field).path("op").asText();
    }

    /** All leaf values (one per literal) for the given field, in whichever block they sit. */
    private List<String> leafValues(List<JsonNode> filters, String field) {
        return filters.stream()
            .flatMap(block -> toList(block.path("groupFilters")).stream())
            .filter(leaf -> field.equals(leaf.path("field").asText()))
            .map(leaf -> leaf.path("values").get(0).asText())
            .toList();
    }

    /** Every value of every leaf for the given field, across all blocks. */
    private List<String> allLeafValues(List<JsonNode> filters, String field) {
        return filters.stream()
            .flatMap(block -> toList(block.path("groupFilters")).stream())
            .filter(leaf -> field.equals(leaf.path("field").asText()))
            .flatMap(leaf -> toList(leaf.path("values")).stream())
            .map(JsonNode::asText)
            .toList();
    }
}

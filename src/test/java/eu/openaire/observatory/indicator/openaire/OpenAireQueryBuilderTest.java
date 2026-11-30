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

import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pure, network-free: asserts the DSL shape built for OpenAIRE's stats-tool "raw?json=" endpoint.
 *
 * <p>Every condition a sub-query carries is a leaf of one {@code op:"AND"} block; several values of
 * one field are a single {@code in} leaf.
 */
class OpenAireQueryBuilderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private static final GeographicScope EUROPE = GeographicScope.europe(List.of());

    private final OpenAireQueryBuilder builder = new OpenAireQueryBuilder(objectMapper);

    @Test
    void publicationCountSubQueryWithSingleAccessModeFilter() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.CLOSED), EUROPE);

        JsonNode query = subQuery.path("query");
        assertThat(query.path("entity").asText()).isEqualTo("result");
        assertThat(query.path("profile").asText()).isEqualTo("openaire_stats");
        assertThat(query.path("select").get(0).path("field").asText()).isEqualTo("result");
        assertThat(query.path("select").get(0).path("aggregate").asText()).isEqualTo("count");

        List<JsonNode> filters = toList(query.path("filters"));
        assertThat(filters).hasSize(1);
        assertThat(leafValues(filters, "result.access mode")).containsExactly("Closed Access");
        assertThat(leafValues(filters, "result.type")).containsExactly("publication");
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
        assertThat(leafValues(filters, "result.year")).containsExactly("2023");
    }

    @Test
    void publicationCountSubQueryWithMultipleAccessModesPutsThemInOneLeaf() {
        ObjectNode subQuery = publicationCountSubQuery(
            YearRange.of(2023), List.of(OpenAireAccessMode.CLOSED, OpenAireAccessMode.EMBARGOED, OpenAireAccessMode.RESTRICTED), EUROPE
        );

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).containsOnlyOnce("result.access mode");
        assertThat(leafValues(filters, "result.access mode"))
            .containsExactly("Closed Access", "Embargo", "Restricted");
        assertThat(subQuery.toString()).contains("{\"field\":\"result.access mode\",\"type\":\"in\",");
    }

    @Test
    void publicationCountSubQueryWithoutAccessModeOmitsThatFilter() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(), EUROPE);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        assertThat(fieldsPresent(filters)).doesNotContain("result.access mode");
    }

    @Test
    void publicationCountSubQueryWithCountryCodeAddsCountryFilter() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(), GeographicScope.europe(List.of("GR")));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        assertThat(leafValues(filters, "result.organization.country.code")).containsExactly("GR");
        // Country given still keeps the continent scope — narrowing, not replacing it.
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
    }

    @Test
    void publicationCountSubQueryWithMultipleCountryCodesPutsThemInOneLeaf() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(), GeographicScope.europe(List.of("GR", "DE")));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.organization.country.code")).containsExactly("DE", "GR");
    }

    @Test
    void theSameCountriesInAnotherOrderOrRepeatedGiveTheSameRequestBody() {
        DimensionFilters ordered = new DimensionFilters(GeographicScope.countries(List.of("GR", "IT")),
            List.of("Article", "Book"), List.of(), List.of(), List.of());
        DimensionFilters permuted = new DimensionFilters(GeographicScope.countries(List.of("IT", "GR", "IT")),
            List.of("Book", "Article", "Book"), List.of(), List.of(), List.of());

        assertThat(builder.resultCountSubQuery(YearRange.of(2023), "software",
                StatusFilter.anyOf(List.of(OpenAireAccessMode.OA, OpenAireAccessMode.CLOSED)), permuted, List.of()))
            .isEqualTo(builder.resultCountSubQuery(YearRange.of(2023), "software",
                StatusFilter.anyOf(List.of(OpenAireAccessMode.CLOSED, OpenAireAccessMode.OA)), ordered, List.of()));
    }

    @Test
    void aCountryListScopeFiltersByCountryWithoutAContinent() {
        GeographicScope scope = GeographicScope.countries(List.of("GR", "GE"));

        for (ObjectNode subQuery : List.of(
                resultCountSubQuery(YearRange.of(2023), List.of(), DimensionFilters.of(scope), "software"),
                resultCountByGroupSubQuery(YearRange.of(2023), List.of(), "software",
                    IndicatorCodes.COUNTRY_DIMENSION, DimensionFilters.of(scope)),
                oaLicenseStatusSubQuery(YearRange.of(2023), OpenAireOaLicenseStatus.CLOSED, scope, true))) {
            List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
            assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.continent");
            assertThat(leafValues(filters, "result.organization.country.code")).containsExactly("GE", "GR");
        }
    }

    @Test
    void theCountryLeafUsesTheInOperator() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(), GeographicScope.countries(List.of("GR")));

        assertThat(subQuery.toString())
            .contains("{\"field\":\"result.organization.country.code\",\"type\":\"in\",\"values\":[\"GR\"]}");
    }

    @Test
    void everySubQueryGroupsByYearFirstAndListsEveryYearOfTheRange() {
        YearRange years = new YearRange(2021, 2024);
        for (ObjectNode subQuery : List.of(
                resultCountSubQuery(years, List.of(), DimensionFilters.of(EUROPE), "software"),
                resultCountByGroupSubQuery(years, List.of(), "software",
                    IndicatorCodes.COUNTRY_DIMENSION, DimensionFilters.of(EUROPE)),
                oaLicenseStatusSubQuery(years, OpenAireOaLicenseStatus.CLOSED, EUROPE, true))) {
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
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2023), List.of(), DimensionFilters.of(EUROPE), "software");

        assertThat(subQuery.toString())
            .contains("{\"field\":\"result.year\",\"type\":\"=\",\"values\":[\"2023\"]}")
            .doesNotContain(">=").doesNotContain("<=");
        assertThat(subQuery.path("query").path("select").get(1).path("field").asText()).isEqualTo("result.year");
    }

    @Test
    void aLongerRangeLengthensTheSubQueryOnlyByItsYears() {
        int shortLength = oaLicenseStatusSubQuery(new YearRange(2023, 2024), OpenAireOaLicenseStatus.CLOSED, EUROPE, true).toString().length();
        int longLength = oaLicenseStatusSubQuery(new YearRange(2015, 2024), OpenAireOaLicenseStatus.CLOSED, EUROPE, true).toString().length();

        // Eight more years of the form ,"2015"
        assertThat(longLength - shortLength).isEqualTo(8 * 7);
    }

    @Test
    void publicationCountSubQueryWithoutCountryCodeOmitsCountryFilter() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(), EUROPE);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
    }

    @Test
    void publicationCountByCountrySubQueryGroupsByCountryInsteadOfFiltering() {
        ObjectNode subQuery = publicationCountByCountrySubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.OA), EUROPE);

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
        ObjectNode subQuery = publicationCountByCountrySubQuery(YearRange.of(2023), List.of(), EUROPE);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        assertThat(fieldsPresent(filters)).doesNotContain("result.access mode");
    }

    @Test
    void seriesRequestWrapsSubQueriesInOrder() throws JsonProcessingException {
        ObjectNode first = publicationCountSubQuery(YearRange.of(2021), List.of(OpenAireAccessMode.OA), EUROPE);
        ObjectNode second = publicationCountSubQuery(YearRange.of(2021), List.of(), EUROPE);

        String json = builder.seriesRequest(List.of(first, second));

        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("verbose").asBoolean()).isFalse();
        assertThat(root.path("series").size()).isEqualTo(2);
        assertThat(root.path("series").get(0)).isEqualTo(first);
        assertThat(root.path("series").get(1)).isEqualTo(second);
    }

    @Test
    void publicationCountSubQueryPutsEveryConditionInOneAndBlock() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.OA), EUROPE);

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
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2023),
            List.of(OpenAireAccessMode.CLOSED, OpenAireAccessMode.EMBARGOED), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> blocks = toList(subQuery.path("query").path("filters"));
        assertThat(blocks).hasSize(1);
        assertThat(blocks.get(0).path("op").asText()).isEqualTo("AND");
        assertThat(fieldsInBlock(blocks.get(0))).containsExactlyInAnyOrder("result.access mode", "result.type",
            "result.organization.country.continent", "result.year", "result.classification", "result.result_fos.lvl1");
        assertThat(leafValues(blocks, "result.access mode")).containsExactly("Closed Access", "Embargo");
        assertThat(leafValues(blocks, "result.classification")).containsExactly("Article", "Book");
        assertThat(leafValues(blocks, "result.result_fos.lvl1")).containsExactly("01 natural sciences", "05 social sciences");
        assertThat(subQuery.toString()).doesNotContain("\"op\":\"OR\"").doesNotContain("contains");
    }

    @Test
    void aSingleValueIsAnEqualityLeaf() {
        ObjectNode subQuery = publicationCountSubQuery(YearRange.of(2023), List.of(OpenAireAccessMode.OA), EUROPE);

        assertThat(subQuery.toString()).contains("{\"field\":\"result.access mode\",\"type\":\"=\",\"values\":[\"Open Access\"]}");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"dataset", "software"})
    void resultCountSubQueryFiltersByTheGivenResultType(String resultType) {
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2023), List.of(), DimensionFilters.of(EUROPE), resultType);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.type")).containsExactly(resultType);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"dataset", "software"})
    void resultCountByGroupSubQueryFiltersByTheGivenResultType(String resultType) {
        ObjectNode subQuery = resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), resultType, IndicatorCodes.CLASSIFICATION_DIMENSION, DimensionFilters.of(EUROPE));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.type")).containsExactly(resultType);
    }

    @Test
    void resultCountByGroupSubQueryGroupsByClassificationField() {
        ObjectNode subQuery = resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.CLASSIFICATION_DIMENSION, DimensionFilters.of(EUROPE));

        JsonNode query = subQuery.path("query");
        List<JsonNode> select = toList(query.path("select"));
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.classification");
        assertThat(select.get(2).path("aggregate").isNull()).isTrue();
    }

    @Test
    void resultCountByGroupSubQueryGroupsByFieldOfScienceField() {
        ObjectNode subQuery = resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION, DimensionFilters.of(EUROPE));

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.result_fos.lvl1");
    }

    @Test
    void resultCountByGroupSubQueryCombinesANonCountryBreakdownWithACountryFilter() {
        ObjectNode subQuery = resultCountByGroupSubQuery(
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
        ObjectNode subQuery = resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.CLASSIFICATION_DIMENSION, DimensionFilters.of(EUROPE));

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
    }

    @Test
    void resultCountSubQueryWithClassificationFilterUsesTheSameFieldAsItsGroupBreakdown() {
        var filters = new DimensionFilters(EUROPE, List.of("Article"), List.of(), List.of(), List.of());
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2023), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(resultFilters, "result.classification")).containsExactly("Article");
    }

    @Test
    void resultCountSubQueryWithMultipleClassificationsPutsThemInOneLeaf() {
        var filters = new DimensionFilters(EUROPE, List.of("Article", "Book"), List.of(), List.of(), List.of());
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2023), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(resultFilters)).containsOnlyOnce("result.classification");
        assertThat(leafValues(resultFilters, "result.classification")).containsExactly("Article", "Book");
    }

    @Test
    void resultCountSubQueryWithFieldOfScienceFilterUsesTheSameFieldAsItsGroupBreakdown() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of("01 natural sciences"), List.of(), List.of());
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2023), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(resultFilters, "result.result_fos.lvl1")).containsExactly("01 natural sciences");
    }

    @Test
    void resultCountByGroupSubQueryCombinesAClassificationFilterWithACountryGroupBreakdown() {
        var filters = new DimensionFilters(EUROPE, List.of("Article"), List.of(), List.of(), List.of());
        ObjectNode subQuery = resultCountByGroupSubQuery(
            YearRange.of(2023), List.of(), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION, IndicatorCodes.COUNTRY_DIMENSION, filters);

        JsonNode query = subQuery.path("query");
        assertThat(query.path("select").get(2).path("field").asText()).isEqualTo("result.organization.country");

        List<JsonNode> resultFilters = toList(query.path("filters"));
        assertThat(leafValues(resultFilters, "result.classification")).containsExactly("Article");
    }

    @Test
    void resultCountSubQueryWithGoldOaFilterAddsGoldOaField() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of(), List.of("1"), List.of());
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2022), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(resultFilters, "result.gold_oa")).containsExactly("1");
        assertThat(fieldsPresent(resultFilters)).doesNotContain("result.green_oa");
    }

    @Test
    void resultCountSubQueryWithGreenOaFilterAddsGreenOaField() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of(), List.of(), List.of("1"));
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2022), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(resultFilters, "result.green_oa")).containsExactly("1");
        assertThat(fieldsPresent(resultFilters)).doesNotContain("result.gold_oa");
    }

    @Test
    void resultCountSubQueryPutsGoldAndGreenOaInTheSingleAndBlock() {
        var filters = new DimensionFilters(EUROPE, List.of(), List.of(), List.of("1"), List.of("1"));
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2022), List.of(), filters, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(resultFilters).hasSize(1);
        assertThat(resultFilters.get(0).path("op").asText()).isEqualTo("AND");
        assertThat(leafValues(resultFilters, "result.gold_oa")).containsExactly("1");
        assertThat(leafValues(resultFilters, "result.green_oa")).containsExactly("1");
    }

    @Test
    void resultCountSubQueryWithoutGoldOrGreenOaOmitsBothFilters() {
        ObjectNode subQuery = resultCountSubQuery(YearRange.of(2022), List.of(), DimensionFilters.of(EUROPE), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);

        List<JsonNode> resultFilters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(resultFilters)).doesNotContain("result.gold_oa", "result.green_oa");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(OpenAireOaLicenseStatus.class)
    void oaLicenseStatusSubQueryUsesTheEuropeMonitorProfile(OpenAireOaLicenseStatus status) {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), status, EUROPE, false);

        assertThat(subQuery.path("query").path("profile").asText()).isEqualTo("europe_monitor");
        assertThat(subQuery.path("query").path("limit").asText()).isEqualTo("0");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(OpenAireOaLicenseStatus.class)
    void oaLicenseStatusSubQueryFiltersByTheStatusAccessMode(OpenAireOaLicenseStatus status) {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), status, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.access mode")).containsExactly(status.accessMode().openAireLiteral());
        assertThat(leafValues(filters, "result.type")).containsExactly("publication");
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
        assertThat(leafValues(filters, "result.year")).containsExactly("2022");
    }

    @Test
    void oaLicenseStatusSubQueryForWithLicenseAddsTheLicenseFlagFilter() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.OA_WITH_LICENSE, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.indi_result_oa_with_license.oa_with_license")).containsExactly("1");
    }

    @Test
    void oaLicenseStatusSubQueryForWithoutLicenseAddsTheOtherLicenseFlagFilter() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.OA_WITHOUT_LICENSE, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.indi_result_oa_without_license.oa_without_license")).containsExactly("1");
    }

    @Test
    void oaLicenseStatusSubQueryForClosedOmitsAnyLicenseFlagFilter() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters))
            .doesNotContain("result.indi_result_oa_with_license.oa_with_license")
            .doesNotContain("result.indi_result_oa_without_license.oa_without_license");
    }

    @Test
    void oaLicenseStatusSubQueryWithAnyStatusOmitsTheAccessModeAndLicenceLeaves() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), null, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters))
            .doesNotContain("result.access mode",
                "result.indi_result_oa_with_license.oa_with_license",
                "result.indi_result_oa_without_license.oa_without_license");
        // still the output types + entity type + Europe + year scope
        assertThat(leafValues(filters, "result.classification"))
            .containsExactly("Article", "Book", "Conference object", "Part of book or chapter of book");
        assertThat(leafValues(filters, "result.year")).containsExactly("2022");
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
    }

    @Test
    void oaLicenseStatusSubQueryNarrowsClassificationToFourOutputTypesInOneLeaf() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.classification"))
            .containsExactly("Article", "Book", "Conference object", "Part of book or chapter of book");
        assertThat(subQuery.toString()).doesNotContain("contains");
        assertThat(subQuery.toString()).contains("{\"field\":\"result.classification\",\"type\":\"in\",");
    }

    @Test
    void oaLicenseStatusSubQueryPutsEveryConditionInOneAndBlock() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(filters).hasSize(1);
        JsonNode andBlock = filters.get(0);
        assertThat(andBlock.path("op").asText()).isEqualTo("AND");
        assertThat(fieldsInBlock(andBlock)).containsExactlyInAnyOrder(
            "result.classification", "result.type", "result.access mode", "result.organization.country.continent", "result.year");
    }

    @Test
    void oaLicenseStatusSubQueryGroupsByClassificationField() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.classification");
        assertThat(select.get(2).path("aggregate").isNull()).isTrue();
    }

    @Test
    void oaLicenseStatusSubQueryWithCountryCodesAddsCountryFilter() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, GeographicScope.europe(List.of("GR", "DE")), false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(leafValues(filters, "result.organization.country.code")).containsExactly("DE", "GR");
        // Country given still keeps the continent scope — narrowing, not replacing it.
        assertThat(leafValues(filters, "result.organization.country.continent")).containsExactly("Europe");
    }

    @Test
    void oaLicenseStatusSubQueryWithoutCountryCodesOmitsCountryFilter() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> filters = toList(subQuery.path("query").path("filters"));
        assertThat(fieldsPresent(filters)).doesNotContain("result.organization.country.code");
    }

    @Test
    void oaLicenseStatusSubQueryWithGroupByCountryAddsASecondSelectGroupField() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, true);

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select).hasSize(4);
        assertThat(select.get(2).path("field").asText()).isEqualTo("result.classification");
        assertThat(select.get(3).path("field").asText()).isEqualTo("result.organization.country");
        assertThat(select.get(3).path("aggregate").isNull()).isTrue();
    }

    @Test
    void oaLicenseStatusSubQueryWithoutGroupByCountryOmitsTheSecondSelectGroupField() {
        ObjectNode subQuery = oaLicenseStatusSubQuery(YearRange.of(2022), OpenAireOaLicenseStatus.CLOSED, EUROPE, false);

        List<JsonNode> select = toList(subQuery.path("query").path("select"));
        assertThat(select).hasSize(3);
    }

    @Test
    void aResultCountSubQueryIsSentExactlyInThisShape() {
        var filters = new DimensionFilters(GeographicScope.europe(List.of("GR")),
            List.of("Article", "Book"), List.of("01 natural sciences"), List.of("1"), List.of("0"));

        ObjectNode subQuery = builder.resultCountSubQuery(new YearRange(2022, 2023), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION,
            StatusFilter.of(OpenAireOaLicenseStatus.OA_WITH_LICENSE), filters, List.of(IndicatorCodes.COUNTRY_DIMENSION));

        assertThat(subQuery.toString()).isEqualTo("{\"query\":{\"parameters\":[],\"select\":[{\"field\":\"result\",\"aggregate\":\"count\"},{\"field\":\"result.year\",\"aggregate\":null},{\"field\":\"result.organization.country\",\"aggregate\":null}],\"filters\":[{\"groupFilters\":[{\"field\":\"result.access mode\",\"type\":\"=\",\"values\":[\"Open Access\"]},{\"field\":\"result.indi_result_oa_with_license.oa_with_license\",\"type\":\"=\",\"values\":[\"1\"]},{\"field\":\"result.type\",\"type\":\"=\",\"values\":[\"publication\"]},{\"field\":\"result.organization.country.continent\",\"type\":\"=\",\"values\":[\"Europe\"]},{\"field\":\"result.organization.country.code\",\"type\":\"in\",\"values\":[\"GR\"]},{\"field\":\"result.year\",\"type\":\"in\",\"values\":[\"2022\",\"2023\"]},{\"field\":\"result.classification\",\"type\":\"in\",\"values\":[\"Article\",\"Book\"]},{\"field\":\"result.result_fos.lvl1\",\"type\":\"=\",\"values\":[\"01 natural sciences\"]},{\"field\":\"result.gold_oa\",\"type\":\"=\",\"values\":[\"1\"]},{\"field\":\"result.green_oa\",\"type\":\"=\",\"values\":[\"0\"]}],\"op\":\"AND\"}],\"entity\":\"result\",\"profile\":\"openaire_stats\",\"limit\":\"0\"}}");
    }

    @Test
    void anOaLicenseStatusSubQueryIsSentExactlyInThisShape() {
        ObjectNode subQuery = builder.oaLicenseStatusSubQuery(YearRange.of(2023), StatusFilter.of(OpenAireOaLicenseStatus.CLOSED),
            GeographicScope.countries(List.of("GR", "DE")),
            List.of(IndicatorCodes.CLASSIFICATION_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION));

        assertThat(subQuery.toString()).isEqualTo("{\"query\":{\"parameters\":[],\"select\":[{\"field\":\"result\",\"aggregate\":\"count\"},{\"field\":\"result.year\",\"aggregate\":null},{\"field\":\"result.classification\",\"aggregate\":null},{\"field\":\"result.organization.country\",\"aggregate\":null}],\"filters\":[{\"groupFilters\":[{\"field\":\"result.classification\",\"type\":\"in\",\"values\":[\"Article\",\"Book\",\"Conference object\",\"Part of book or chapter of book\"]},{\"field\":\"result.type\",\"type\":\"=\",\"values\":[\"publication\"]},{\"field\":\"result.access mode\",\"type\":\"=\",\"values\":[\"Closed Access\"]},{\"field\":\"result.organization.country.code\",\"type\":\"in\",\"values\":[\"DE\",\"GR\"]},{\"field\":\"result.year\",\"type\":\"=\",\"values\":[\"2023\"]}],\"op\":\"AND\"}],\"entity\":\"result\",\"profile\":\"europe_monitor\",\"limit\":\"0\"}}");
    }

    private ObjectNode publicationCountSubQuery(YearRange years, List<OpenAireAccessMode> modes, GeographicScope scope) {
        return resultCountSubQuery(years, modes, DimensionFilters.of(scope), OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION);
    }

    private ObjectNode publicationCountByCountrySubQuery(YearRange years, List<OpenAireAccessMode> modes, GeographicScope scope) {
        return resultCountByGroupSubQuery(years, modes, OpenAireQueryBuilder.RESULT_TYPE_PUBLICATION,
            IndicatorCodes.COUNTRY_DIMENSION, DimensionFilters.of(scope));
    }

    private ObjectNode resultCountSubQuery(
            YearRange years, List<OpenAireAccessMode> modes, DimensionFilters filters, String resultType) {
        return builder.resultCountSubQuery(years, resultType, StatusFilter.anyOf(modes), filters, List.of());
    }

    private ObjectNode resultCountByGroupSubQuery(
            YearRange years, List<OpenAireAccessMode> modes, String resultType, String dimensionCode, DimensionFilters filters) {
        return builder.resultCountSubQuery(years, resultType, StatusFilter.anyOf(modes), filters, List.of(dimensionCode));
    }

    private ObjectNode oaLicenseStatusSubQuery(
            YearRange years, OpenAireOaLicenseStatus status, GeographicScope scope, boolean byCountry) {
        return builder.oaLicenseStatusSubQuery(years, status == null ? StatusFilter.ANY : StatusFilter.of(status), scope,
            byCountry
                ? List.of(IndicatorCodes.CLASSIFICATION_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION)
                : List.of(IndicatorCodes.CLASSIFICATION_DIMENSION));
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

    /** Every value of every leaf for the given field, across all blocks. */
    private List<String> leafValues(List<JsonNode> filters, String field) {
        return filters.stream()
            .flatMap(block -> toList(block.path("groupFilters")).stream())
            .filter(leaf -> field.equals(leaf.path("field").asText()))
            .flatMap(leaf -> toList(leaf.path("values")).stream())
            .map(JsonNode::asText)
            .toList();
    }
}

package eu.openaire.observatory.indicator.openaire;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.MissingPeriodHandling;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.plan.QuerySecurityScope;
import eu.openaire.observatory.indicator.plan.ResolvedDimension;
import eu.openaire.observatory.indicator.plan.ResolvedFilter;
import eu.openaire.observatory.indicator.plan.ResolvedTimeRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * The stats-tool call is stubbed by an ExchangeFunction returning a canned raw?json= response.
 * capturedRequests holds the decoded "json" query parameter of every request, so tests can assert on
 * the DSL sent as well as the result.
 */
class OpenAireStatsToolIndicatorQueryHandlerTest {

    private static final IndicatorDefinitionCatalog DEFINITIONS = new IndicatorDefinitionCatalog();

    private final List<String> capturedRequests = new ArrayList<>();

    @Test
    void accessStatusShareOaFilterCountsOnlyOpenAccess() {
        var handler = handlerReturning("{\"data\":[[[\"30\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(25.0);
        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"values\":[\"Open Access\"]");
        assertThat(numeratorQuery).doesNotContain("Closed Access").doesNotContain("Embargo").doesNotContain("Restricted");
    }

    @Test
    void accessStatusShareClosedFilterReturnsOnlyClosedStatus() {
        var handler = handlerReturning("{\"data\":[[[\"50\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("CLOSED")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(50 * 100.0 / 120);
        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"values\":[\"Closed Access\"]");
        assertThat(numeratorQuery).doesNotContain("Embargo").doesNotContain("Restricted").doesNotContain("Open Access");
    }

    @Test
    void accessStatusShareEmbargoedFilterReturnsOnlyEmbargoedStatus() {
        var handler = handlerReturning("{\"data\":[[[\"25\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("EMBARGOED")));

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"values\":[\"Embargo\"]");
        assertThat(numeratorQuery).doesNotContain("Closed Access").doesNotContain("Restricted").doesNotContain("Open Access");
    }

    @Test
    void accessStatusShareRestrictedFilterReturnsOnlyRestrictedStatus() {
        var handler = handlerReturning("{\"data\":[[[\"15\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("RESTRICTED")));

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"values\":[\"Restricted\"]");
        assertThat(numeratorQuery).doesNotContain("Closed Access").doesNotContain("Embargo").doesNotContain("Open Access");
    }

    @Test
    void datasetsAccessStatusShareUsesDatasetEntityTypeInsteadOfPublication() {
        var handler = handlerReturning("{\"data\":[[[\"30\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));

        var result = handler.execute(plan(definition(IndicatorCodes.DATASETS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(25.0);
        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"values\":[\"dataset\"]");
        assertThat(numeratorQuery).doesNotContain("\"values\":[\"publication\"]");
    }

    @Test
    void accessStatusShareInFilterAggregatesGivenStatuses() {
        var handler = handlerReturning("{\"data\":[[[\"90\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(
            IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.IN, List.of("CLOSED", "EMBARGOED", "RESTRICTED")
        ));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(75.0);
        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"type\":\"in\",\"values\":[\"Closed Access\",\"Embargo\",\"Restricted\"]");
    }

    @Test
    void accessStatusShareNotEqFilterAggregatesEverythingExceptGivenStatus() {
        var handler = handlerReturning("{\"data\":[[[\"90\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.NOT_EQ, List.of("OA")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(75.0);
        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"type\":\"in\",\"values\":[\"Closed Access\",\"Embargo\",\"Restricted\"]");
    }

    @Test
    void accessStatusShareNotInFilterAggregatesEverythingExceptGivenStatuses() {
        var handler = handlerReturning("{\"data\":[[[\"90\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(
            IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.NOT_IN, List.of("CLOSED", "EMBARGOED")
        ));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(75.0);
        String numeratorQuery = firstSubQuery(capturedRequests.get(0));
        assertThat(numeratorQuery).contains("\"type\":\"in\",\"values\":[\"Open Access\",\"Restricted\"]");
    }

    @Test
    void accessStatusShareReturnsNullOnZeroDenominator() {
        var handler = handlerReturning("{\"data\":[[[\"0\",\"@Y\"]],[[\"0\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isNull();
    }

    @Test
    void accessStatusShareOverATimeRangeIssuesOnePairForTheWholeRange() {
        var handler = handlerReturning(
            "{\"data\":[[[\"10\",\"2021\"],[\"20\",\"2022\"]],[[\"100\",\"2021\"],[\"100\",\"2022\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var timeRange = yearRange(2021, 2022);

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), timeRange));

        assertThat(result.dimensions()).containsExactly("period");
        assertThat(result.data()).hasSize(2);
        assertThat(result.data().get(0).dimensions().get("period")).isEqualTo("2021");
        assertThat(result.data().get(0).value()).isEqualTo(10.0);
        assertThat(result.data().get(1).dimensions().get("period")).isEqualTo("2022");
        assertThat(result.data().get(1).value()).isEqualTo(20.0);
        assertThat(subQueries(capturedRequests.get(0))).hasSize(2).allSatisfy(query -> assertThat(query)
            .contains("{\"field\":\"result.year\",\"type\":\"in\",\"values\":[\"2021\",\"2022\"]}"));
    }

    @Test
    void aYearWithoutARowIsAZeroCount() {
        var handler = handlerReturning("{\"data\":[[[\"7\",\"2022\"]]]}");

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), yearRange(2021, 2023)));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get("period")).containsExactly("2021", "2022", "2023");
        assertThat(result.data()).extracting(IndicatorDataPoint::value).containsExactly(0L, 7L, 0L);
    }

    @Test
    void aRangeWithoutAnyRowIsAllZeroCounts() {
        var handler = handlerReturning("{\"data\":[[]]}");

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), yearRange(2021, 2022)));

        assertThat(result.data()).extracting(IndicatorDataPoint::value).containsExactly(0L, 0L);
    }

    @Test
    void aYearWithoutARowIsANullShare() {
        var handler = handlerReturning("{\"data\":[[[\"30\",\"2022\"]],[[\"120\",\"2022\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), yearRange(2021, 2022)));

        assertThat(result.data()).extracting(IndicatorDataPoint::value).containsExactly(null, 25.0);
    }

    @Test
    void aYearOutsideTheRangeIsRejected() {
        var handler = handlerReturning("{\"data\":[[[\"1\",\"1920\"],[\"7\",\"2022\"]]]}");
        var plan = plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), yearRange(2021, 2023));

        assertThatThrownBy(() -> handler.execute(plan))
            .isInstanceOf(OpenAireQueryException.class)
            .hasMessageContaining("1920").hasMessageContaining("2021-2023");
    }

    @Test
    void aRowWithoutAYearIsRejected() {
        for (String row : List.of("[\"7\",null]", "[\"7\",\"\"]", "[\"7\",\"n/a\"]")) {
            var handler = handlerReturning("{\"data\":[[" + row + "]]}");
            var plan = plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), yearRange(2021, 2023));

            assertThatThrownBy(() -> handler.execute(plan))
                .isInstanceOf(OpenAireQueryException.class).hasMessageContaining("without a year");
        }
    }

    @Test
    void aShareDividesByTheResultsOfTheFourAccessModes() {
        var handler = handlerReturning("{\"data\":[[[\"30\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(subQueries(capturedRequests.get(0)).get(1)).contains(
            "{\"field\":\"result.access mode\",\"type\":\"in\","
                + "\"values\":[\"Closed Access\",\"Embargo\",\"Open Access\",\"Restricted\"]}");
    }

    @Test
    void aPointHasAPeriodOnlyWhenThePlanHasATimeRange() {
        var definition = definition(IndicatorCodes.PUBLICATIONS_COUNT);

        var withoutRange = handlerReturning("{\"data\":[[[\"5\",\"@Y\"]]]}").execute(plan(definition, List.of(), List.of(), null));
        var withRange = handlerReturning("{\"data\":[[[\"5\",\"2022\"]]]}")
            .execute(plan(definition, List.of(), List.of(), yearRange(2022, 2022)));

        assertThat(withoutRange.data()).singleElement()
            .satisfies(dp -> assertThat(dp.dimensions()).isEmpty());
        assertThat(withRange.data()).singleElement()
            .satisfies(dp -> assertThat(dp.dimensions()).containsExactly(java.util.Map.entry("period", "2022")));
    }

    @Test
    void aStatusThatIsOnlyFilteredDoesNotNameThePoints() {
        var handler = handlerReturning("{\"data\":[[[\"5\",\"2022\",\"GR\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, groupBy, yearRange(2022, 2022)));

        assertThat(result.data()).singleElement().satisfies(dp ->
            assertThat(dp.dimensions()).containsOnlyKeys(IndicatorCodes.COUNTRY_DIMENSION, "period"));
    }

    @Test
    void aBreakdownValueTheStatsToolReturnsAsNullIsKept() {
        var handler = handlerReturning("{\"data\":[[[\"5\",\"2022\",null],[\"7\",\"2022\",\"Article\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.CLASSIFICATION_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, yearRange(2022, 2022)));

        assertThat(result.data())
            .extracting(dp -> dp.dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION), IndicatorDataPoint::value)
            .containsExactly(tuple(null, 5L), tuple("Article", 7L));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"data\":[]}",
        "{\"data\":[[[\"1\",\"2021\"]],[[\"1\",\"2021\"]]]}"
    })
    void aResponseWithAnotherNumberOfSeriesIsRejected(String response) {
        var handler = handlerReturning(response);
        var plan = plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), yearRange(2021, 2021));

        assertThatThrownBy(() -> handler.execute(plan))
            .isInstanceOf(OpenAireQueryException.class).hasMessageContaining("series");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[\"1\",\"2021\"]",
        "[\"1\",\"2021\",\"GR\",\"Article\"]",
        "[\"many\",\"2021\",\"GR\"]"
    })
    void aRowOfAnotherShapeIsRejected(String row) {
        var handler = handlerReturning("{\"data\":[[" + row + "]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));
        var plan = plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, yearRange(2021, 2021));

        assertThatThrownBy(() -> handler.execute(plan)).isInstanceOf(OpenAireQueryException.class);
    }

    @Test
    void everyCountryOfAListedScopeGetsACountForEveryYear() {
        GeographicScopeStrategy scopes = requested -> GeographicScope.countries(List.of("GR", "GE"));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));
        var handler = handlerReturning("{\"data\":[[[\"5\",\"2022\",\"GR\"]]]}", scopes);

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, yearRange(2021, 2022)));

        assertThat(result.data()).extracting(
                dp -> dp.dimensions().get("period"), dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION), IndicatorDataPoint::value)
            .containsExactly(tuple("2021", "GR", 0L), tuple("2021", "GE", 0L), tuple("2022", "GR", 5L), tuple("2022", "GE", 0L));
    }

    @Test
    void aContinentScopeReportsOnlyTheCountriesSeenInTheRange() {
        var country = new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "IL"));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));
        var handler = handlerReturning("{\"data\":[[[\"5\",\"2022\",\"GR\"]]]}");

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(country), groupBy, yearRange(2021, 2022)));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION), IndicatorDataPoint::value)
            .containsExactly(tuple("GR", 0L), tuple("GR", 5L));
    }

    @Test
    void aListedCountryWithoutResultsHasANullShare() {
        GeographicScopeStrategy scopes = requested -> GeographicScope.countries(List.of("GR", "GE"));
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));
        var handler = handlerReturning("{\"data\":[[],[[\"50\",\"2022\",\"GR\"]]]}", scopes);

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, groupBy, yearRange(2022, 2022)));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION), IndicatorDataPoint::value)
            .containsExactly(tuple("GR", 0.0), tuple("GE", null));
    }

    @Test
    void aValueSeenInOneSeriesIsAZeroCountInTheOthers() {
        var groupBy = List.of(
            new ResolvedDimension(IndicatorCodes.ACCESS_STATUS_DIMENSION), new ResolvedDimension(IndicatorCodes.CLASSIFICATION_DIMENSION));
        var handler = handlerReturning("{\"data\":[[[\"9\",\"@Y\",\"Article\"]],[[\"4\",\"@Y\",\"Book\"]],[],[]]}");

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, null));

        assertThat(result.data()).hasSize(8);
        assertThat(result.data()).extracting(IndicatorDataPoint::value).containsExactly(9L, 0L, 0L, 4L, 0L, 0L, 0L, 0L);
    }

    @Test
    void accessStatusShareWithCountryFilterUsesSingleCountrySubQuery() {
        var handler = handlerReturning("{\"data\":[[[\"30\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(
            new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")),
            new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR"))
        );

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(25.0);
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.organization.country.code\"").contains("\"GR\"");
    }

    @Test
    void accessStatusShareWithMultipleCountriesPutsThemInOneLeaf() {
        var handler = handlerReturning("{\"data\":[[[\"30\",\"@Y\"]],[[\"120\",\"@Y\"]]]}");
        var filters = List.of(
            new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")),
            new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "DE"))
        );

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(25.0);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"field\":\"result.organization.country.code\"");
        assertThat(request).contains("\"values\":[\"DE\",\"GR\"]").doesNotContain("\"op\":\"OR\"");
    }

    @Test
    void accessStatusShareGroupedByCountryReturnsOneRowPerCountry() {
        var handler = handlerReturning(
            "{\"data\":[[[\"10\",\"@Y\",\"GR\"],[\"5\",\"@Y\",\"DE\"]],[[\"40\",\"@Y\",\"GR\"],[\"50\",\"@Y\",\"DE\"]]]}"
        );
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, groupBy, null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(result.data()).hasSize(2);
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("GR");
            assertThat(dp.value()).isEqualTo(25.0);
        });
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("DE");
            assertThat(dp.value()).isEqualTo(10.0);
        });
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.organization.country\"");
    }

    @Test
    void accessStatusShareFilteredByCountryGroupedByCountryCombinesBoth() {
        var handler = handlerReturning(
            "{\"data\":[[[\"10\",\"@Y\",\"GR\"],[\"5\",\"@Y\",\"DE\"]],[[\"40\",\"@Y\",\"GR\"],[\"50\",\"@Y\",\"DE\"]]]}"
        );
        var filters = List.of(
            new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")),
            new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "DE"))
        );
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, groupBy, null));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION))
            .containsExactlyInAnyOrder("GR", "DE");
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"field\":\"result.organization.country\"");
        assertThat(request).contains("\"field\":\"result.organization.country.code\"").contains("\"GR\"").contains("\"DE\"");
    }

    @Test
    void accessStatusShareGroupedByCountryTreatsCountryAbsentFromNumeratorAsZero() {
        var handler = handlerReturning(
            "{\"data\":[[[\"10\",\"@Y\",\"GR\"]],[[\"40\",\"@Y\",\"GR\"],[\"50\",\"@Y\",\"DE\"]]]}"
        );
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, groupBy, null));

        assertThat(result.data()).hasSize(2);
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("DE");
            assertThat(dp.value()).isEqualTo(0.0);
        });
    }

    @Test
    void datasetsAccessStatusShareGroupedByCountryUsesDatasetEntityType() {
        var handler = handlerReturning(
            "{\"data\":[[[\"10\",\"@Y\",\"GR\"]],[[\"40\",\"@Y\",\"GR\"]]]}"
        );
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.DATASETS_ACCESS_STATUS_SHARE), filters, groupBy, null));

        assertThat(result.data()).hasSize(1);
        assertThat(result.data().get(0).value()).isEqualTo(25.0);
        assertThat(capturedRequests.get(0)).contains("\"values\":[\"dataset\"]");
    }

    @Test
    void publicationsCountFilteredBySingleAccessStatusReturnsOneCount() {
        var handler = handlerReturning("{\"data\":[[[\"4242\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, List.of(), null));

        assertThat(result.data()).hasSize(1);
        assertThat(result.data().get(0).value()).isEqualTo(4242L);
    }

    @Test
    void publicationsCountGroupedByAccessStatusReturnsFourRows() {
        var handler = handlerReturning("{\"data\":[[[\"1\",\"@Y\"]],[[\"2\",\"@Y\"]],[[\"3\",\"@Y\"]],[[\"4\",\"@Y\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.ACCESS_STATUS_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.ACCESS_STATUS_DIMENSION);
        assertThat(result.data()).hasSize(4);
        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.ACCESS_STATUS_DIMENSION))
            .containsExactlyInAnyOrder("OA", "CLOSED", "EMBARGOED", "RESTRICTED");
    }

    @Test
    void publicationsCountGroupedByOaLicenseStatusSplitsOpenAccessByLicenceFlag() {
        var handler = handlerReturning("{\"data\":[[[\"1\",\"@Y\"]],[[\"2\",\"@Y\"]],[[\"3\",\"@Y\"]],[[\"4\",\"@Y\"]],[[\"5\",\"@Y\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION);
        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION))
            .containsExactly("OA_WITH_LICENSE", "OA_WITHOUT_LICENSE", "EMBARGOED", "RESTRICTED", "CLOSED");
        List<String> subQueries = subQueries(capturedRequests.get(0));
        assertThat(subQueries).hasSize(5);
        assertThat(subQueries.get(0)).contains("result.indi_result_oa_with_license.oa_with_license").contains("Open Access");
        assertThat(subQueries.get(1)).contains("result.indi_result_oa_without_license.oa_without_license").contains("Open Access");
        assertThat(subQueries.get(2)).contains("Embargo").doesNotContain("indi_result_oa");
        assertThat(subQueries.get(3)).contains("Restricted").doesNotContain("indi_result_oa");
        assertThat(subQueries.get(4)).contains("Closed Access").doesNotContain("indi_result_oa");
    }

    @Test
    void publicationsCountByOaLicenseStatusAndCountryKeepsCountryFilterOnEverySubQuery() {
        var handler = handlerReturning("{\"data\":[[],[],[],[],[]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "DE")));
        var groupBy = List.of(
            new ResolvedDimension(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION), new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, groupBy, null));

        assertThat(subQueries(capturedRequests.get(0))).hasSize(5).allSatisfy(query ->
            assertThat(query).contains("\"values\":[\"DE\",\"GR\"]").contains("result.organization.country.code"));
    }

    @Test
    void publicationsCountWithCountryFilterAddsCountryCodeToRequest() {
        var handler = handlerReturning("{\"data\":[[[\"777\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(777L);
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.organization.country.code\"").contains("\"GR\"");
    }

    @Test
    void publicationsCountWithoutCountryFilterOmitsCountryCode() {
        var handler = handlerReturning("{\"data\":[[[\"777\",\"@Y\"]]]}");

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), null));

        assertThat(capturedRequests.get(0)).doesNotContain("result.organization.country.code");
    }

    @Test
    void publicationsCountWithMultipleCountriesPutsThemInOneLeaf() {
        var handler = handlerReturning("{\"data\":[[[\"999\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "DE")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(999L);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"field\":\"result.organization.country.code\"");
        assertThat(request).contains("\"values\":[\"DE\",\"GR\"]");
        assertThat(request).doesNotContain("\"op\":\"OR\"");
    }

    @Test
    void publicationsCountFilteredByCountriesAndGroupedByAccessStatusAndCountryNarrowsEveryAccessStatusQuery() {
        var handler = handlerReturning("{\"data\":[[[\"10\",\"@Y\",\"GR\"],[\"5\",\"@Y\",\"DE\"]],[[\"1\",\"@Y\",\"GR\"]],[[\"1\",\"@Y\",\"GR\"]],[[\"1\",\"@Y\",\"GR\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "DE")));
        var groupBy = List.of(
            new ResolvedDimension(IndicatorCodes.ACCESS_STATUS_DIMENSION), new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, groupBy, null));

        // The stats tool ignores an OR block of per-country leaves when also grouping by country,
        // so the filter must reach it as a single multi-value leaf.
        assertThat(capturedRequests).isNotEmpty();
        assertThat(capturedRequests.get(0))
            .contains("\"field\":\"result.organization.country\"")
            .contains("\"values\":[\"DE\",\"GR\"]")
            .doesNotContain("\"op\":\"OR\"");
    }

    @Test
    void publicationsCountGroupedByCountryReturnsOneRowPerCountry() {
        var handler = handlerReturning("{\"data\":[[[\"10\",\"@Y\",\"GR\"],[\"5\",\"@Y\",\"DE\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(result.data()).hasSize(2);
        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION))
            .containsExactlyInAnyOrder("GR", "DE");
        assertThat(result.data()).extracting(IndicatorDataPoint::value).containsExactlyInAnyOrder(10L, 5L);
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.organization.country\"");
    }

    @Test
    void publicationsCountGroupedByCountryTreatsNullCountCellAsZero() {
        var handler = handlerReturning("{\"data\":[[[null,\"@Y\",\"GR\"],[\"5\",\"@Y\",\"DE\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, null));

        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("GR");
            assertThat(dp.value()).isEqualTo(0L);
        });
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("DE");
            assertThat(dp.value()).isEqualTo(5L);
        });
    }

    @Test
    void publicationsCountTreatsNullAndBlankCellsAsZero() {
        for (String cell : List.of("null", "\"null\"", "\"\"")) {
            var handler = handlerReturning("{\"data\":[[[" + cell + ",\"@Y\"]]]}");

            var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), null));

            assertThat(result.data().get(0).value()).isEqualTo(0L);
        }
    }

    @Test
    void accessStatusShareGroupedByCountryTreatsNullNumeratorCellAsZero() {
        var handler = handlerReturning(
            "{\"data\":[[[null,\"@Y\",\"GR\"]],[[\"40\",\"@Y\",\"GR\"]]]}"
        );
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, groupBy, null));

        assertThat(result.data()).hasSize(1);
        assertThat(result.data().get(0).value()).isEqualTo(0.0);
    }

    @Test
    void accessStatusShareGroupedByCountryReturnsNullRatioForNullDenominatorCell() {
        var handler = handlerReturning(
            "{\"data\":[[[\"10\",\"@Y\",\"GR\"]],[[null,\"@Y\",\"GR\"]]]}"
        );
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, groupBy, null));

        assertThat(result.data()).hasSize(1);
        assertThat(result.data().get(0).value()).isNull();
    }

    @Test
    void accessStatusShareTreatsNullCellsAsZeroAndYieldsNullRatio() {
        var handler = handlerReturning("{\"data\":[[[null,\"@Y\"]],[[null,\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.ACCESS_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isNull();
    }

    @Test
    void oaLicenseStatusCountTreatsNullCountCellAsZero() {
        var handler = handlerReturning("{\"data\":[[[null,\"@Y\",\"Article\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, FilterOperator.EQ, List.of("CLOSED")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(0L);
    }

    @Test
    void publicationsCountFilteredByCountryGroupedByCountryCombinesBoth() {
        var handler = handlerReturning("{\"data\":[[[\"18400\",\"@Y\",\"BE\"],[\"4210\",\"@Y\",\"GR\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("BE", "GR")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, groupBy, null));

        assertThat(result.data()).hasSize(2);
        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION))
            .containsExactlyInAnyOrder("BE", "GR");
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"field\":\"result.organization.country\"");
        assertThat(request).contains("\"field\":\"result.organization.country.code\"").contains("\"BE\"").contains("\"GR\"");
    }

    @Test
    void publicationsCountGroupedByClassificationReturnsOneRowPerClassification() {
        var handler = handlerReturning("{\"data\":[[[\"1985015\",\"@Y\",\"Article\"],[\"66287\",\"@Y\",\"Book\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.CLASSIFICATION_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), groupBy, null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.CLASSIFICATION_DIMENSION);
        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION))
            .containsExactlyInAnyOrder("Article", "Book");
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.classification\"");
    }

    @Test
    void publicationsCountGroupedByFieldOfScienceWithCountryFilterCombinesBoth() {
        var handler = handlerReturning("{\"data\":[[[\"452008\",\"@Y\",\"01 natural sciences\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, groupBy, null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION);
        assertThat(result.data().get(0).dimensions().get(IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION))
            .isEqualTo("01 natural sciences");
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"field\":\"result.result_fos.lvl1\"");
        assertThat(request).contains("\"field\":\"result.organization.country.code\"").contains("\"GR\"");
    }

    @Test
    void publicationsCountFilteredByClassificationWithNoGroupByReturnsOneCount() {
        var handler = handlerReturning("{\"data\":[[[\"1985015\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.CLASSIFICATION_DIMENSION, FilterOperator.EQ, List.of("Article")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(1985015L);
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.classification\"").contains("\"Article\"");
    }

    @Test
    void publicationsCountFilteredByClassificationGroupedByCountryCombinesBoth() {
        var handler = handlerReturning("{\"data\":[[[\"26\",\"@Y\",\"AD\"],[\"1556\",\"@Y\",\"AL\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.CLASSIFICATION_DIMENSION, FilterOperator.EQ, List.of("Article")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, groupBy, null));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION))
            .containsExactlyInAnyOrder("AD", "AL");
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"field\":\"result.organization.country\"");
        assertThat(request).contains("\"field\":\"result.classification\"").contains("\"Article\"");
    }

    @Test
    void datasetsCountFilteredByClassificationReturnsOneCount() {
        var handler = handlerReturning("{\"data\":[[[\"648\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.CLASSIFICATION_DIMENSION, FilterOperator.EQ, List.of("Dataset")));

        var result = handler.execute(plan(definition(IndicatorCodes.DATASETS_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(648L);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"values\":[\"dataset\"]");
        assertThat(request).contains("\"field\":\"result.classification\"").contains("\"Dataset\"");
    }

    @Test
    void datasetsCountFiltersByDatasetInsteadOfPublication() {
        var handler = handlerReturning("{\"data\":[[[\"120641\",\"@Y\"]]]}");

        var result = handler.execute(plan(definition(IndicatorCodes.DATASETS_COUNT), List.of(), List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(120641L);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"values\":[\"dataset\"]");
        assertThat(request).doesNotContain("\"values\":[\"publication\"]");
    }

    @Test
    void datasetsCountGroupedByCountryReturnsOneRowPerCountry() {
        var handler = handlerReturning("{\"data\":[[[\"648\",\"@Y\",\"GR\"],[\"50\",\"@Y\",\"DE\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.DATASETS_COUNT), List.of(), groupBy, null));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION))
            .containsExactlyInAnyOrder("GR", "DE");
    }

    @Test
    void datasetsCountGroupedByClassificationReturnsOneRowPerClassification() {
        var handler = handlerReturning("{\"data\":[[[\"1\",\"@Y\",\"Clinical Trial\"],[\"99\",\"@Y\",\"Collection\"],[\"648\",\"@Y\",\"Dataset\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.CLASSIFICATION_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.DATASETS_COUNT), filters, groupBy, null));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION))
            .containsExactlyInAnyOrder("Clinical Trial", "Collection", "Dataset");
        assertThat(result.data()).extracting(IndicatorDataPoint::value).containsExactlyInAnyOrder(1L, 99L, 648L);
    }

    @Test
    void softwareCountFilteredByClassificationReturnsOneCount() {
        var handler = handlerReturning("{\"data\":[[[\"11883\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.CLASSIFICATION_DIMENSION, FilterOperator.EQ, List.of("Software")));

        var result = handler.execute(plan(definition(IndicatorCodes.SOFTWARE_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(11883L);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"values\":[\"software\"]");
        assertThat(request).contains("\"field\":\"result.classification\"").contains("\"Software\"");
    }

    @Test
    void softwareCountFiltersBySoftwareInsteadOfPublicationOrDataset() {
        var handler = handlerReturning("{\"data\":[[[\"11883\",\"@Y\"]]]}");

        var result = handler.execute(plan(definition(IndicatorCodes.SOFTWARE_COUNT), List.of(), List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(11883L);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"values\":[\"software\"]");
        assertThat(request).doesNotContain("\"values\":[\"publication\"]").doesNotContain("\"values\":[\"dataset\"]");
    }

    @Test
    void softwareCountGroupedByCountryReturnsOneRowPerCountry() {
        var handler = handlerReturning("{\"data\":[[[\"648\",\"@Y\",\"GR\"],[\"50\",\"@Y\",\"DE\"]]]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.SOFTWARE_COUNT), List.of(), groupBy, null));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION))
            .containsExactlyInAnyOrder("GR", "DE");
    }

    @Test
    void softwareCountGroupedByClassificationReturnsOneRowPerClassification() {
        var handler = handlerReturning("{\"data\":[[[\"3\",\"@Y\",\"Other ORP type\"],[\"1\",\"@Y\",\"Review\"],[\"11883\",\"@Y\",\"Software\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.CLASSIFICATION_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.SOFTWARE_COUNT), filters, groupBy, null));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION))
            .containsExactlyInAnyOrder("Other ORP type", "Review", "Software");
        assertThat(result.data()).extracting(IndicatorDataPoint::value).containsExactlyInAnyOrder(3L, 1L, 11883L);
    }

    @Test
    void publicationsCountWithGoldOaFilterAddsGoldOaFieldToRequest() {
        var handler = handlerReturning("{\"data\":[[[\"674409\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.GOLD_OA_DIMENSION, FilterOperator.EQ, List.of("YES")));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(674409L);
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.gold_oa\"").contains("\"1\"");
    }

    @Test
    void publicationsCountWithGreenOaFilterAddsGreenOaFieldToRequest() {
        var handler = handlerReturning("{\"data\":[[[\"1000000\",\"@Y\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.GREEN_OA_DIMENSION, FilterOperator.EQ, List.of("NO")));

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, List.of(), null));

        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.green_oa\"").contains("\"0\"");
    }

    @Test
    void publicationsCountWithBothGoldAndGreenOaFiltersAddsBothFieldsToRequest() {
        var handler = handlerReturning("{\"data\":[[[\"372972\",\"@Y\"]]]}");
        var filters = List.of(
            new ResolvedFilter(IndicatorCodes.GOLD_OA_DIMENSION, FilterOperator.EQ, List.of("YES")),
            new ResolvedFilter(IndicatorCodes.GREEN_OA_DIMENSION, FilterOperator.EQ, List.of("YES"))
        );

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), filters, List.of(), null));

        assertThat(result.data().get(0).value()).isEqualTo(372972L);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"field\":\"result.gold_oa\"");
        assertThat(request).contains("\"field\":\"result.green_oa\"");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(OpenAireOaLicenseStatus.class)
    void oaLicenseStatusCountRoutesToTheEuropeMonitorProfile(OpenAireOaLicenseStatus status) {
        var handler = handlerReturning("{\"data\":[[[\"1030508\",\"@Y\",\"Article\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, FilterOperator.EQ, List.of(status.name())));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), filters, List.of(), null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.CLASSIFICATION_DIMENSION);
        assertThat(result.data().get(0).dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION)).isEqualTo("Article");
        assertThat(result.data().get(0).value()).isEqualTo(1030508L);
        String request = capturedRequests.get(0);
        assertThat(request).contains("\"profile\":\"europe_monitor\"");
        assertThat(request).contains("\"values\":[\"" + status.accessMode().openAireLiteral() + "\"]");
    }

    @Test
    void oaLicenseStatusCountPassesTheCountryFilterThrough() {
        var handler = handlerReturning("{\"data\":[[[\"120\",\"@Y\",\"Article\"]]]}");
        var filters = List.of(
            new ResolvedFilter(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, FilterOperator.EQ, List.of("CLOSED")),
            new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR"))
        );

        handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), filters, List.of(), null));

        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.organization.country.code\"");
        assertThat(capturedRequests.get(0)).contains("\"values\":[\"GR\"]");
    }

    @Test
    void oaLicenseStatusCountGroupedByCountryReturnsOneRowPerClassificationPerCountry() {
        var handler = handlerReturning("{\"data\":[[[\"2\",\"@Y\",\"Article\",\"AD\"],[\"177\",\"@Y\",\"Article\",\"AL\"],[\"5\",\"@Y\",\"Book\",\"AL\"]]]}");
        var filters = List.of(new ResolvedFilter(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, FilterOperator.EQ, List.of("CLOSED")));
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), filters, groupBy, null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.CLASSIFICATION_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(result.data()).hasSize(4);
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION)).isEqualTo("Article");
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("AD");
            assertThat(dp.value()).isEqualTo(2L);
        });
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION)).isEqualTo("Book");
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("AL");
            assertThat(dp.value()).isEqualTo(5L);
        });
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.organization.country\"");
    }

    @Test
    void oaLicenseStatusCountWithLicenseReturnsMultipleClassificationRows() {
        var handler = handlerReturning(
            "{\"data\":[[[\"1030508\",\"@Y\",\"Article\"],[\"10649\",\"@Y\",\"Book\"],[\"88822\",\"@Y\",\"Conference object\"]]]}"
        );
        var filters = List.of(new ResolvedFilter(
            IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, FilterOperator.EQ, List.of("OA_WITH_LICENSE")
        ));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), filters, List.of(), null));

        assertThat(result.data()).extracting(dp -> dp.dimensions().get(IndicatorCodes.CLASSIFICATION_DIMENSION))
            .containsExactlyInAnyOrder("Article", "Book", "Conference object");
        assertThat(capturedRequests.get(0))
            .contains("\"field\":\"result.indi_result_oa_with_license.oa_with_license\"");
    }

    @Test
    void oaLicenseStatusCountGroupedByStatusFansOutOneSubQueryPerStatus() {
        var handler = handlerReturning(
            "{\"data\":[[[\"100\",\"@Y\",\"Article\"]],[[\"90\",\"@Y\",\"Article\"]],[[\"10\",\"@Y\",\"Article\"]],[[\"5\",\"@Y\",\"Article\"]],[[\"200\",\"@Y\",\"Article\"]]]}"
        );
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), List.of(), groupBy, null));

        assertThat(capturedRequests).hasSize(1);
        assertThat(result.dimensions())
            .containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION);
        assertThat(result.data()).hasSize(5);
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION)).isEqualTo("OA_WITH_LICENSE");
            assertThat(dp.value()).isEqualTo(100L);
        });
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION)).isEqualTo("CLOSED");
            assertThat(dp.value()).isEqualTo(200L);
        });
    }

    @Test
    void oaLicenseStatusCountGroupedByStatusAndCountryTagsBoth() {
        var handler = handlerReturning(
            "{\"data\":["
                + "[[\"2\",\"@Y\",\"Article\",\"GR\"]],[[\"3\",\"@Y\",\"Article\",\"GR\"]],[[\"1\",\"@Y\",\"Article\",\"GR\"]],"
                + "[[\"0\",\"@Y\",\"Article\",\"GR\"]],[[\"7\",\"@Y\",\"Article\",\"GR\"]]]}"
        );
        var groupBy = List.of(
            new ResolvedDimension(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION),
            new ResolvedDimension(IndicatorCodes.COUNTRY_DIMENSION)
        );

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), List.of(), groupBy, null));

        assertThat(result.dimensions()).containsExactly(
            IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION
        );
        assertThat(result.data()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION)).isEqualTo("OA_WITHOUT_LICENSE");
            assertThat(dp.dimensions().get(IndicatorCodes.COUNTRY_DIMENSION)).isEqualTo("GR");
            assertThat(dp.value()).isEqualTo(3L);
        });
        assertThat(capturedRequests.get(0)).contains("\"field\":\"result.organization.country\"");
    }

    @Test
    void oaLicenseStatusCountWithNoStatusFilterOrGroupOmitsTheAccessModeLeaf() {
        var handler = handlerReturning("{\"data\":[[[\"5000\",\"@Y\",\"Article\"]]]}");

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), List.of(), List.of(), null));

        assertThat(result.dimensions()).containsExactly(IndicatorCodes.CLASSIFICATION_DIMENSION);
        assertThat(result.data().get(0).value()).isEqualTo(5000L);
        String request = capturedRequests.get(0);
        assertThat(request).doesNotContain("result.access mode");
        assertThat(request).doesNotContain("oa_with_license").doesNotContain("oa_without_license");
    }

    @Test
    void oaLicenseStatusCountGroupedByStatusOverATimeRangeIssuesOneSubQueryPerStatus() {
        var series = "[[\"1\",\"2022\",\"Article\"],[\"2\",\"2023\",\"Article\"]]";
        var handler = handlerReturning("{\"data\":[" + String.join(",", java.util.Collections.nCopies(5, series)) + "]}");
        var groupBy = List.of(new ResolvedDimension(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION));

        var result = handler.execute(plan(definition(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT), List.of(), groupBy, yearRange(2022, 2023)));

        assertThat(capturedRequests).hasSize(1);
        assertThat(subQueries(capturedRequests.get(0))).hasSize(5);
        assertThat(result.data()).hasSize(10);
        assertThat(result.data()).filteredOn(dp -> "2023".equals(dp.dimensions().get("period")))
            .hasSize(5).extracting(IndicatorDataPoint::value).containsOnly(2L);
        assertThat(result.dimensions()).contains(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, "period");
    }

    @Test
    void theStrategyDecidesTheCountriesOfAQueryThatNamesNone() {
        GeographicScopeStrategy scopes = requested -> GeographicScope.countries(requested.isEmpty() ? List.of("GR", "GE") : requested);

        handlerReturning("{\"data\":[[[\"5\",\"@Y\"]]]}", scopes)
            .execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(), List.of(), null));

        assertThat(capturedRequests.get(0)).contains("\"values\":[\"GE\",\"GR\"]").doesNotContain("continent");
    }

    @Test
    void requestedCountriesReplaceTheStrategysOwn() {
        GeographicScopeStrategy scopes = requested -> GeographicScope.countries(requested.isEmpty() ? List.of("GR", "GE") : requested);
        ResolvedFilter country = new ResolvedFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("DE"));

        handlerReturning("{\"data\":[[[\"5\",\"@Y\"]]]}", scopes)
            .execute(plan(definition(IndicatorCodes.PUBLICATIONS_COUNT), List.of(country), List.of(), null));

        assertThat(capturedRequests.get(0)).contains("\"values\":[\"DE\"]").doesNotContain("\"GE\"").doesNotContain("continent");
    }

    /** The sub-queries of a request, in order. */
    private static List<String> subQueries(String request) {
        return List.of(request.split("\\},\\{\"query\":"));
    }

    private static String firstSubQuery(String request) {
        return request.substring(0, request.indexOf("}},{\"query\":"));
    }

    /** {@code @Y} in the response stands for the current year, the one a query without a time range covers. */
    private OpenAireStatsToolIndicatorQueryHandler handlerReturning(String responseJson) {
        return handlerReturning(responseJson, new EuropeScopeStrategy());
    }

    private OpenAireStatsToolIndicatorQueryHandler handlerReturning(String responseJson, GeographicScopeStrategy scopes) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> {
            String rawJson = request.url().getRawQuery().substring("json=".length());
            capturedRequests.add(URLDecoder.decode(rawJson, StandardCharsets.UTF_8));
            ClientResponse response = ClientResponse.create(HttpStatus.OK)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .body(responseJson.replace("@Y", String.valueOf(Year.now().getValue())))
                .build();
            return Mono.just(response);
        });
        OpenAireStatsToolClient client = new OpenAireStatsToolClient(builder, "https://openaire.test/stats-tool/");
        return new OpenAireStatsToolIndicatorQueryHandler(new OpenAireQueryBuilder(new ObjectMapper()), client, scopes);
    }

    private static ResolvedTimeRange yearRange(int fromYear, int toYear) {
        return new ResolvedTimeRange(fromYear, toYear, MissingPeriodHandling.ZERO_FILL);
    }

    private static IndicatorExecutionPlan plan(IndicatorDefinition definition, List<ResolvedFilter> filters,
                                                List<ResolvedDimension> groupBy, ResolvedTimeRange timeRange) {
        return new IndicatorExecutionPlan(
            definition, null, filters, groupBy, timeRange, null, QuerySecurityScope.unrestricted(), 1000, List.of()
        );
    }

    private static IndicatorDefinition definition(String indicatorCode) {
        return DEFINITIONS.get(indicatorCode);
    }
}

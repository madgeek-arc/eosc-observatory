package eu.openaire.observatory.indicator.preset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.preset.view.PresetView;
import eu.openaire.observatory.indicator.preset.view.RenderStyle;
import eu.openaire.observatory.indicator.preset.view.TimeScope;
import eu.openaire.observatory.indicator.preset.view.ViewSelector;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Locks the {@code GET /indicators/presets} wire shape now that the record serializes directly (no DTO). */
class IndicatorPresetSerializationTest {

    private final IndicatorDefinitionCatalog definitionCatalog = new IndicatorDefinitionCatalog();
    private final IndicatorPresetCatalog catalog = new IndicatorPresetCatalog(definitionCatalog);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    @Test
    void serializesToTheExpectedFieldsWithEnumsAsWireStringsAndNoOrder() {
        JsonNode json = objectMapper.valueToTree(catalog.get("oa-1"));

        assertThat(fieldNames(json)).containsExactlyInAnyOrder(
            "id", "label", "group", "views", "format", "indicatorCode", "presetFilters",
            "allowedSeriesAggregations", "allowedAllCountriesAggregations", "wholeScopeAvailable");

        assertThat(json.get("id").asText()).isEqualTo("oa-1");
        assertThat(json.get("group").asText()).isEqualTo("Open Access Publications");
        assertThat(json.get("format").asText()).isEqualTo("percentage");
        assertThat(json.get("presetFilters").get("accessStatus").get(0).asText()).isEqualTo("OA");
        assertThat(json.get("allowedSeriesAggregations").get(0).asText()).isEqualTo("AVG");
        assertThat(json.get("allowedAllCountriesAggregations")).extracting(JsonNode::asText)
            .containsExactly("AVG", "MEDIAN", "MIN", "MAX");
        assertThat(json.has("order")).isFalse();
        assertThat(json.has("source")).isFalse();
        assertThat(json.has("chartType")).isFalse();
    }

    @Test
    void viewsSerializeAsTaggedRenderStyleEntries() {
        JsonNode views = objectMapper.valueToTree(catalog.get("oa-1")).get("views");

        assertThat(views.isArray()).isTrue();
        assertThat(views).hasSize(4);
        views.forEach(view -> assertThat(fieldNames(view)).containsExactlyInAnyOrder(
            "countryScope", "timeScope", "renderStyles", "fullWidth", "format"));

        JsonNode allCountriesSingleYear = findView(views, "ALL_COUNTRIES", "SINGLE_YEAR");
        assertThat(allCountriesSingleYear.get("format").asText()).isEqualTo("percentage");
        assertThat(allCountriesSingleYear.get("renderStyles")).hasSize(1);
        assertThat(allCountriesSingleYear.get("renderStyles").get(0).get("style").asText()).isEqualTo("SCALAR");
        assertThat(findView(views, "SELECTED_COUNTRIES", "SINGLE_YEAR").get("renderStyles").get(0).get("style").asText())
            .isEqualTo("PROGRESS_BARS");
    }

    @Test
    void viewWithoutASelectorOmitsTheKey() {
        JsonNode view = objectMapper.valueToTree(
            new PresetView(CountryScope.ALL_COUNTRIES, TimeScope.SINGLE_YEAR, RenderStyle.SCALAR));

        assertThat(fieldNames(view)).containsExactlyInAnyOrder(
            "countryScope", "timeScope", "renderStyles", "fullWidth");
    }

    @Test
    void aViewsGroupingAndStatisticsSettingsStayOffTheWire() {
        JsonNode views = objectMapper.valueToTree(catalog.get("od-8")).get("views");

        views.forEach(view -> assertThat(fieldNames(view)).doesNotContain("classificationBreakdown", "statisticsFolded"));
    }

    @Test
    void singleStyleViewOmitsTheLabelKey() {
        JsonNode view = objectMapper.valueToTree(
            new PresetView(CountryScope.ALL_COUNTRIES, TimeScope.SINGLE_YEAR, RenderStyle.SCALAR));

        assertThat(fieldNames(view.get("renderStyles").get(0))).containsExactly("style");
    }

    @Test
    void multiStyleViewSerializesEachOptionWithItsLabel() {
        JsonNode views = objectMapper.valueToTree(catalog.get("ost-1")).get("views");
        JsonNode selectedRange = findView(views, "SELECTED_COUNTRIES", "TIME_RANGE");

        JsonNode renderStyles = selectedRange.get("renderStyles");
        assertThat(renderStyles).hasSize(3);
        assertThat(renderStyles.get(0).get("style").asText()).isEqualTo("YEAR_ADOPTED_TABLE");
        assertThat(renderStyles.get(0).get("label").asText()).isEqualTo("Year adopted");
        assertThat(renderStyles.get(1).get("style").asText()).isEqualTo("COVERAGE_TREND");
        assertThat(renderStyles.get(1).get("label").asText()).isEqualTo("Coverage trend");
        assertThat(renderStyles.get(2).get("style").asText()).isEqualTo("LATEST_YEAR_YES_NO_TABLE");
        assertThat(renderStyles.get(2).get("label").asText()).isEqualTo("Latest year");
    }

    @Test
    void viewSelectorSerializesWithItsDimensionAndMembers() {
        JsonNode view = objectMapper.valueToTree(new PresetView(
            CountryScope.SELECTED_COUNTRIES, TimeScope.TIME_RANGE, RenderStyle.MULTI_LINE_CHARTS,
            new ViewSelector("accessStatus", null, List.of("OA", "CLOSED"))));

        JsonNode selector = view.get("selector");
        assertThat(selector).isNotNull();
        assertThat(selector.get("dimension").asText()).isEqualTo("accessStatus");
        assertThat(selector.get("label").isNull()).isTrue();
        assertThat(selector.get("members")).hasSize(2);
        assertThat(selector.get("members").get(0).asText()).isEqualTo("OA");
    }

    private static JsonNode findView(JsonNode views, String countryScope, String timeScope) {
        for (JsonNode view : views) {
            if (countryScope.equals(view.get("countryScope").asText())
                && timeScope.equals(view.get("timeScope").asText())) {
                return view;
            }
        }
        throw new AssertionError("no view for " + countryScope + "/" + timeScope);
    }

    @Test
    void everyPresetSerializesWithoutAnOrderKeyAndWithAResolvedFormat() {
        for (IndicatorPreset preset : catalog.getAll()) {
            JsonNode json = objectMapper.valueToTree(preset);
            assertThat(json.has("order")).as(preset.id() + " must not expose order").isFalse();
            assertThat(json.has("source")).as(preset.id() + " must not expose source").isFalse();
            assertThat(json.get("format").isTextual()).as(preset.id() + " format resolved").isTrue();
        }
    }

    @Test
    void presetValueLabelsSerializeOnlyWhenTheyArePresent() {
        JsonNode oa8 = objectMapper.valueToTree(catalog.get("oa-8"));
        assertThat(oa8.has("labels")).as("the PresetValueLabels wrapper never leaks to the wire").isFalse();
        assertThat(oa8.get("valueLabels").get("true").asText()).isEqualTo("Has national monitoring");
        assertThat(oa8.get("valueLabels").get("false").asText()).isEqualTo("Does not have national monitoring");
        assertThat(oa8.get("missingValueLabel").asText()).isEqualTo("N/A");

        JsonNode oa1 = objectMapper.valueToTree(catalog.get("oa-1"));
        assertThat(oa1.has("valueLabels")).isFalse();
        assertThat(oa1.has("missingValueLabel")).isFalse();
    }

    @Test
    void yesNoFormatPresetSerializesFormatAsYesNo() {
        List<String> yesNoIds = catalog.getAll().stream()
            .filter(preset -> "yes-no".equals(objectMapper.valueToTree(preset).get("format").asText()))
            .map(IndicatorPreset::id)
            .toList();

        assertThat(yesNoIds).contains("oa-8"); // COUNTRY_INITIATIVE_STATUS -> yes-no
    }
}

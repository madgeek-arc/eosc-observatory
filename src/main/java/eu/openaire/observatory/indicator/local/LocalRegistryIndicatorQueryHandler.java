package eu.openaire.observatory.indicator.local;

import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.handler.IndicatorResults;
import eu.openaire.observatory.indicator.handler.IndicatorQueryHandler;
import eu.openaire.observatory.indicator.handler.HandlerKeys;
import eu.openaire.observatory.indicator.handler.ProviderIndicatorRoutes;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.service.StakeholderService;
import eu.openaire.observatory.service.SurveyService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Real handler for the 2 "local registry" indicators (survey.countries_with_validated_answers,
 * stakeholder.participating_countries_count) — unlike every other handler in this package, neither
 * makes an external HTTP call: both wrap existing local services directly (SurveyService,
 * StakeholderService), which in turn talk to this app's own registry backend.
 *
 * <p>stakeholder.participating_countries_count is hardcoded to stakeholderType "eosc-sb"
 * (UserGroup.GroupType.EOSC_SB) — the EOSC Steering Board country representatives — rather than
 * exposed as a client-filterable dimension, so this handler calls
 * {@link StakeholderService#getWithFilter(String, String)} (inherited from CrudService) directly
 * instead of promoting a type-filtering method into StakeholderService.
 */
@Service
public class LocalRegistryIndicatorQueryHandler implements IndicatorQueryHandler {

    public static final String HANDLER_KEY = HandlerKeys.LOCAL_REGISTRY;

    private static final String EOSC_SB_STAKEHOLDER_TYPE = "eosc-sb";

    private final SurveyService surveyService;
    private final StakeholderService stakeholderService;

    private final ProviderIndicatorRoutes routes = new ProviderIndicatorRoutes(HANDLER_KEY, Map.ofEntries(
            Map.entry(IndicatorCodes.COUNTRIES_WITH_VALIDATED_ANSWERS, this::queryCountriesWithValidatedAnswers),
            Map.entry(IndicatorCodes.STAKEHOLDER_PARTICIPATING_COUNTRIES_COUNT, this::queryParticipatingCountriesCount)
    ));

    public LocalRegistryIndicatorQueryHandler(SurveyService surveyService, StakeholderService stakeholderService) {
        this.surveyService = surveyService;
        this.stakeholderService = stakeholderService;
    }

    @Override
    public String handlerKey() {
        return HANDLER_KEY;
    }

    @Override
    public Set<String> supportedIndicatorKeys() {
        return routes.keys();
    }

    @Override
    public IndicatorResult execute(IndicatorExecutionPlan plan) {
        return routes.execute(plan);
    }

    /**
     * Deduplicated — getCountriesWithValidatedAnswer returns one entry per validated answer, not per
     * distinct country. An optional country filter narrows the count to just the requested
     * country/countries that are among the validated ones.
     */
    private IndicatorResult queryCountriesWithValidatedAnswers(IndicatorExecutionPlan plan) {
        String surveyId = plan.requiredFilterValue(IndicatorCodes.SURVEY_ID_DIMENSION);
        List<String> validatedCountries = surveyService.getCountriesWithValidatedAnswer(surveyId).stream().distinct().toList();
        long count = countMatchingRequestedCountries(plan, validatedCountries);
        return flatResult(plan, count);
    }

    /** An optional country filter narrows the count to just the requested country/countries among the participating ones. */
    private IndicatorResult queryParticipatingCountriesCount(IndicatorExecutionPlan plan) {
        Set<Stakeholder> stakeholders = stakeholderService.getWithFilter("type", EOSC_SB_STAKEHOLDER_TYPE);
        List<String> participatingCountries = stakeholders == null ? List.of() : stakeholders.stream()
            .map(Stakeholder::getCountry)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        long count = countMatchingRequestedCountries(plan, participatingCountries);
        return flatResult(plan, count);
    }

    /** Narrows to the country filter's values (if any were given), else the full distinct-country count. */
    private static long countMatchingRequestedCountries(IndicatorExecutionPlan plan, List<String> countries) {
        List<String> requestedCountries = plan.filterValues(IndicatorCodes.COUNTRY_DIMENSION);
        return requestedCountries.isEmpty()
            ? countries.size()
            : requestedCountries.stream().distinct().filter(countries::contains).count();
    }

    private static IndicatorResult flatResult(IndicatorExecutionPlan plan, long value) {
        return IndicatorResults.of(plan, List.of(), List.of(new IndicatorDataPoint(Map.of(), value)));
    }
}

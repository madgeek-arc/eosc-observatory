package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.dimension.OpenScienceArea;

import java.util.List;
import java.util.Map;

/** Survey question codes for the members of the survey-backed dimensions and for fixed questions. */
final class SurveyQuestionCodes {

    /** Number of researchers (FTE) per country. */
    static final String RESEARCHERS = "Question1";
    static final String SOFTWARE_OPEN_SOURCE_SETS = "Question73";
    static final String LONG_TERM_PRESERVATION = "Question89";
    static final String CITIZEN_SCIENCE_NEW_PROJECTS = "Question101";

    /** One Yes/No survey question per initiativeType member. */
    private static final Map<String, String> BY_INITIATIVE_TYPE = OpenScienceArea.initiativeQuestionCodes();

    /** One numeric ("in millions of Euros") survey question per investmentArea member. */
    private static final Map<String, String> BY_INVESTMENT_AREA = OpenScienceArea.investmentQuestionCodes();

    private SurveyQuestionCodes() {
    }

    static String forInitiativeType(String initiativeType) {
        String questionCode = BY_INITIATIVE_TYPE.get(initiativeType);
        if (questionCode == null) {
            throw new IllegalStateException("No survey question mapped for initiativeType: " + initiativeType);
        }
        return questionCode;
    }

    static String forInvestmentArea(String investmentArea) {
        String questionCode = BY_INVESTMENT_AREA.get(investmentArea);
        if (questionCode == null) {
            throw new IllegalStateException("No survey question mapped for investmentArea: " + investmentArea);
        }
        return questionCode;
    }

    /** Every investmentArea member with a question. */
    static List<String> investmentAreas() {
        return List.copyOf(BY_INVESTMENT_AREA.keySet());
    }

    /**
     * A policy question's nested "Is this policy mandatory?" sub-question, always
     * {@code questionCode + ".1"} (e.g. Question18 -> Question18.1, Question6.3 -> Question6.3.1),
     * confirmed live for every "*_POLICY" member. Only meaningful for a policy question.
     */
    static String mandatory(String policyQuestionCode) {
        return policyQuestionCode + ".1";
    }
}

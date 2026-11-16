package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.OpenScienceArea;
import eu.openaire.observatory.indicator.model.OpenScienceArea.InitiativeKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Survey question codes for the members of the survey-backed dimensions and for fixed questions.
 * Codes are the composite field names of the "eosc-sb" survey models and are stable across survey
 * years.
 */
final class SurveyQuestionCodes {

    /** Number of researchers (FTE) per country. */
    static final String RESEARCHERS = "Question1";
    static final String SOFTWARE_OPEN_SOURCE_SETS = "Question73";
    static final String LONG_TERM_PRESERVATION = "Question89";
    static final String CITIZEN_SCIENCE_NEW_PROJECTS = "Question101";

    /** The policy on immediate open access to publications, a sub-question of the publications policy. */
    static final String IMMEDIATE_OA_POLICY = "Question6.3";

    /** One Yes/No question per initiativeType member, in area then kind order. */
    private static final Map<String, String> BY_INITIATIVE_TYPE = initiativeTypeCodes();

    /** One numeric ("in millions of Euros") question per investmentArea member, in area order. */
    private static final Map<String, String> BY_INVESTMENT_AREA = investmentAreaCodes();

    /**
     * The questions served by the {@code eosc.sb.answers} named query: per area the policy, its
     * mandatory sub-question, the financial strategy, monitoring and investment questions, then the
     * immediate open access policy, long-term preservation and new citizen-science projects. Other
     * questions, such as those read from external datasets, have their own per-year query.
     */
    static final List<String> ANSWERS_BUNDLE = answersBundleCodes();

    private static final Set<String> ANSWERS_BUNDLE_SET = Set.copyOf(ANSWERS_BUNDLE);

    private SurveyQuestionCodes() {
    }

    /** An area's questions: the amount invested, and whether the country has each kind of initiative. */
    private record AreaQuestions(String investment, String policy, String financialStrategy, String monitoring) {

        String initiative(InitiativeKind kind) {
            return switch (kind) {
                case POLICY -> policy;
                case FINANCIAL_STRATEGY -> financialStrategy;
                case MONITORING_INITIATIVE -> monitoring;
            };
        }
    }

    private static AreaQuestions questions(OpenScienceArea area) {
        return switch (area) {
            case OA_PUBLICATION -> new AreaQuestions("Question56", "Question6", "Question7", "Question54");
            case FAIR_DATA -> new AreaQuestions("Question64", "Question14", "Question15", "Question62");
            case DATA_MANAGEMENT -> new AreaQuestions("Question60", "Question10", "Question11", "Question58");
            case OPEN_DATA -> new AreaQuestions("Question68", "Question18", "Question19", "Question66");
            case SOFTWARE -> new AreaQuestions("Question72", "Question22", "Question23", "Question70");
            case SERVICES -> new AreaQuestions("Question76", "Question26", "Question27", "Question74");
            case REPOSITORIES_CONNECT -> new AreaQuestions("Question80", "Question30", "Question31", "Question78");
            case DATA_STEWARDSHIP -> new AreaQuestions("Question84", "Question34", "Question35", "Question82");
            case REPOSITORIES_PRESERVATION -> new AreaQuestions("Question88", "Question38", "Question39", "Question86");
            case TRAINING -> new AreaQuestions("Question92", "Question42", "Question43", "Question90");
            case ASSESSMENT -> new AreaQuestions("Question96", "Question46", "Question47", "Question94");
            case CITIZEN_SCIENCE -> new AreaQuestions("Question100", "Question50", "Question51", "Question98");
        };
    }

    static String investment(OpenScienceArea area) {
        return questions(area).investment();
    }

    static String initiative(OpenScienceArea area, InitiativeKind kind) {
        return questions(area).initiative(kind);
    }

    /** Question code by initiativeType member code, including the immediate open access policy. */
    static Map<String, String> byInitiativeType() {
        return BY_INITIATIVE_TYPE;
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

    /** Whether {@code eosc.sb.answers} serves the question. */
    static boolean inAnswersBundle(String questionCode) {
        return ANSWERS_BUNDLE_SET.contains(questionCode);
    }

    /**
     * A policy question's nested "Is this policy mandatory?" sub-question, always
     * {@code questionCode + ".1"} (e.g. Question18 -> Question18.1, Question6.3 -> Question6.3.1),
     * confirmed live for every "*_POLICY" member. Only meaningful for a policy question.
     */
    static String mandatory(String policyQuestionCode) {
        return policyQuestionCode + ".1";
    }

    private static Map<String, String> initiativeTypeCodes() {
        Map<String, String> codes = new LinkedHashMap<>();
        for (OpenScienceArea area : OpenScienceArea.values()) {
            for (InitiativeKind kind : InitiativeKind.values()) {
                codes.put(area.initiativeType(kind), initiative(area, kind));
            }
        }
        codes.put(OpenScienceArea.IMMEDIATE_OA_POLICY, IMMEDIATE_OA_POLICY);
        return Collections.unmodifiableMap(codes);
    }

    private static List<String> answersBundleCodes() {
        List<String> codes = new ArrayList<>();
        for (OpenScienceArea area : OpenScienceArea.values()) {
            String policy = initiative(area, InitiativeKind.POLICY);
            codes.add(policy);
            codes.add(mandatory(policy));
            codes.add(initiative(area, InitiativeKind.FINANCIAL_STRATEGY));
            codes.add(initiative(area, InitiativeKind.MONITORING_INITIATIVE));
            codes.add(investment(area));
        }
        codes.add(IMMEDIATE_OA_POLICY);
        codes.add(LONG_TERM_PRESERVATION);
        codes.add(CITIZEN_SCIENCE_NEW_PROJECTS);
        return List.copyOf(codes);
    }

    private static Map<String, String> investmentAreaCodes() {
        Map<String, String> codes = new LinkedHashMap<>();
        for (OpenScienceArea area : OpenScienceArea.values()) {
            codes.put(area.name(), investment(area));
        }
        return Collections.unmodifiableMap(codes);
    }
}

package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.OpenScienceArea;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SurveyQuestionCodesTest {

    @Test
    void everyAreaHasAnInvestmentQuestionAndOneQuestionPerInitiativeKind() {
        for (OpenScienceArea area : OpenScienceArea.values()) {
            assertThat(SurveyQuestionCodes.investment(area)).startsWith("Question");
            for (OpenScienceArea.InitiativeKind kind : OpenScienceArea.InitiativeKind.values()) {
                assertThat(SurveyQuestionCodes.initiative(area, kind)).as(area + " " + kind).startsWith("Question");
            }
        }
    }

    @Test
    void noQuestionCodeIsUsedByTwoAreaCells() {
        var seen = new HashSet<String>();
        for (OpenScienceArea area : OpenScienceArea.values()) {
            assertThat(seen.add(SurveyQuestionCodes.investment(area))).as(SurveyQuestionCodes.investment(area)).isTrue();
            for (OpenScienceArea.InitiativeKind kind : OpenScienceArea.InitiativeKind.values()) {
                String code = SurveyQuestionCodes.initiative(area, kind);
                assertThat(seen.add(code)).as(code).isTrue();
            }
        }
        assertThat(seen).hasSize(48);
    }

    @Test
    void initiativeQuestionCodesCoverTheGridAndImmediateOaPolicy() {
        Map<String, String> codes = SurveyQuestionCodes.byInitiativeType();

        assertThat(codes).hasSize(37)
            .containsEntry("OA_PUBLICATION_POLICY", "Question6")
            .containsEntry("IMMEDIATE_OA_POLICY", "Question6.3")
            .containsEntry("OA_PUBLICATION_FINANCIAL_STRATEGY", "Question7")
            .containsEntry("OA_PUBLICATION_MONITORING_INITIATIVE", "Question54")
            .containsEntry("SERVICES_POLICY", "Question26")
            .containsEntry("REPOSITORIES_PRESERVATION_FINANCIAL_STRATEGY", "Question39");
    }

    @Test
    void investmentAreasFollowAreaOrder() {
        assertThat(SurveyQuestionCodes.investmentAreas()).first().isEqualTo("OA_PUBLICATION");
        assertThat(SurveyQuestionCodes.forInvestmentArea("CITIZEN_SCIENCE")).isEqualTo("Question100");
    }

    @Test
    void theAnswersBundleHasTheSixtyThreeIndicatorQuestions() {
        assertThat(SurveyQuestionCodes.ANSWERS_BUNDLE).hasSize(63).doesNotHaveDuplicates();

        var expected = new HashSet<String>(SurveyQuestionCodes.byInitiativeType().values());
        for (OpenScienceArea area : OpenScienceArea.values()) {
            expected.add(SurveyQuestionCodes.investment(area));
            expected.add(SurveyQuestionCodes.mandatory(SurveyQuestionCodes.initiative(area, OpenScienceArea.InitiativeKind.POLICY)));
        }
        expected.add(SurveyQuestionCodes.LONG_TERM_PRESERVATION);
        expected.add(SurveyQuestionCodes.CITIZEN_SCIENCE_NEW_PROJECTS);

        assertThat(SurveyQuestionCodes.ANSWERS_BUNDLE).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(SurveyQuestionCodes.ANSWERS_BUNDLE).contains("Question6", "Question6.1", "Question6.3", "Question50.1",
            "Question89", "Question101");
    }

    @Test
    void externalDatasetQuestionsAreNotInTheAnswersBundle() {
        for (String code : List.of("Question1", "Question57", "Question69", "Question73", "Question77", "Question97")) {
            assertThat(SurveyQuestionCodes.inAnswersBundle(code)).as(code).isFalse();
        }
        assertThat(SurveyQuestionCodes.inAnswersBundle(SurveyQuestionCodes.RESEARCHERS)).isFalse();
        assertThat(SurveyQuestionCodes.inAnswersBundle(SurveyQuestionCodes.SOFTWARE_OPEN_SOURCE_SETS)).isFalse();
        assertThat(SurveyQuestionCodes.inAnswersBundle("Question6.3.1")).isFalse();
        assertThat(SurveyQuestionCodes.inAnswersBundle("Question89")).isTrue();
    }
}

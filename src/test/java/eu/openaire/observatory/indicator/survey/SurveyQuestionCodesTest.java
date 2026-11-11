package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.OpenScienceArea;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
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
}

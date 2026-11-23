package eu.openaire.observatory.domain;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurveyAnswerRevisionsAggregationTest {

    @Test
    void constructorDoesNotAddHistoryEntryUntilFirstRevision() {
        SurveyAnswer surveyAnswer = new SurveyAnswer();

        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(surveyAnswer);

        assertSame(surveyAnswer, aggregation.getSurveyAnswer());
        assertNotNull(aggregation.getCreated());
        assertEquals(0, surveyAnswer.getHistory().getEntries().size());
    }

    @Test
    void applyRevisionAddsMissingFieldAndUpdatesHistoryMetadata() {
        SurveyAnswer surveyAnswer = createSurveyAnswer();
        surveyAnswer.getHistory().addEntry("seed", "manager", "", new Date(1_000L), History.HistoryAction.UPDATED);
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(surveyAnswer);

        Revision revision = new Revision();
        revision.setField("section.question");
        revision.setValue("updated");
        revision.setAction(new Action().setType(Action.Type.ADD));

        Editor editor = new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(5_000L));

        aggregation.applyRevision(revision, editor);

        JSONObject section = (JSONObject) aggregation.getSurveyAnswer().getAnswer().get("section");
        assertEquals("updated", section.get("question"));
        assertEquals(1, aggregation.getRevisions().size());
        assertEquals(editor, aggregation.getEditors().getFirst());
        assertEquals("editor@example.org", aggregation.getSurveyAnswer().getMetadata().getModifiedBy());
        assertEquals(editor.getUpdateDate(), aggregation.getSurveyAnswer().getMetadata().getModificationDate());
        // the pre-existing "seed" entry is untouched; applyRevision appends its own new entry
        assertEquals(2, aggregation.getSurveyAnswer().getHistory().getEntries().size());
        assertEquals(History.HistoryAction.UPDATED, aggregation.getSurveyAnswer().getHistory().getEntries().getLast().getAction());
        assertEquals(editor.getUpdateDate().getTime(), aggregation.getSurveyAnswer().getHistory().getEntries().getLast().getTime());
        assertEquals(1, aggregation.getSurveyAnswer().getHistory().getEntries().getLast().getEditors().size());

        // a second revision from the same aggregation mutates its own entry in place rather than adding another
        Editor secondEditor = new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(130_000L));
        Revision secondRevision = new Revision();
        secondRevision.setField("section.question");
        secondRevision.setValue("updated again");
        secondRevision.setAction(new Action().setType(Action.Type.UPDATE));
        aggregation.applyRevision(secondRevision, secondEditor);
        assertEquals(2, aggregation.getSurveyAnswer().getHistory().getEntries().size());
        assertEquals(secondEditor.getUpdateDate().getTime(), aggregation.getSurveyAnswer().getHistory().getEntries().getLast().getTime());
    }

    @Test
    void addEditorMergesRepeatedUpdatesFromSameEditorWithinOneMinute() {
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(createSurveyAnswer());
        aggregation.getEditors().clear();

        Editor first = new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(10_000L));
        Editor repeated = new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(40_000L));

        aggregation.addEditor(first);
        aggregation.addEditor(repeated);

        assertEquals(1, aggregation.getEditors().size());
        assertEquals(repeated.getUpdateDate(), aggregation.getEditors().getFirst().getUpdateDate());
    }

    @Test
    void addEditorKeepsSeparateEntriesAfterOneMinuteGap() {
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(createSurveyAnswer());
        aggregation.getEditors().clear();

        aggregation.addEditor(new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(10_000L)));
        aggregation.addEditor(new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(80_001L)));

        assertEquals(2, aggregation.getEditors().size());
    }

    @Test
    void addEditorAppendsDifferentConcurrentEditor() {
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(createSurveyAnswer());
        aggregation.getEditors().clear();

        Editor first = new Editor()
                .setUser("alice@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(10_000L));
        Editor different = new Editor()
                .setUser("bob@example.org")
                .setRole("contributor")
                .setUpdateDate(new Date(10_500L));

        aggregation.addEditor(first);
        aggregation.addEditor(different);

        assertEquals(2, aggregation.getEditors().size());
        assertEquals("alice@example.org", aggregation.getEditors().get(0).getUser());
        assertEquals("bob@example.org", aggregation.getEditors().get(1).getUser());
    }

    @Test
    void applyRevisionDeleteOfMissingFieldDoesNotThrowAndIsNotRecorded() {
        SurveyAnswer surveyAnswer = createSurveyAnswer();
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(surveyAnswer);

        Revision revision = new Revision();
        revision.setField("section.missing");
        revision.setAction(new Action().setType(Action.Type.DELETE));

        Editor editor = new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(5_000L));

        assertFalse(aggregation.applyRevision(revision, editor));

        assertEquals(0, aggregation.getRevisions().size());
        assertEquals(0, aggregation.getEditors().size());
        assertEquals(0, aggregation.getSurveyAnswer().getHistory().getEntries().size());
        assertEquals("initial", aggregation.getSurveyAnswer().getMetadata().getModifiedBy());
    }

    @Test
    void applyRevisionDeleteRemovesArrayElementAtClientFieldPath() {
        SurveyAnswer surveyAnswer = createSurveyAnswer();
        JSONArray items = new JSONArray();
        items.add("a");
        items.add("b");
        items.add("c");
        JSONObject section = new JSONObject();
        section.put("items", items);
        surveyAnswer.getAnswer().put("section", section);
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(surveyAnswer);

        Revision revision = new Revision();
        revision.setField("section.items.[2]");
        revision.setAction(new Action().setType(Action.Type.DELETE));

        aggregation.applyRevision(revision, new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(5_000L)));

        JSONObject updated = (JSONObject) aggregation.getSurveyAnswer().getAnswer().get("section");
        assertEquals(List.of("a", "b"), updated.get("items"));
    }

    @Test
    void applyRevisionMoveOfMissingFieldDoesNotThrowAndIsNotRecorded() {
        SurveyAnswer surveyAnswer = createSurveyAnswer();
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(surveyAnswer);

        Revision revision = new Revision();
        revision.setField("section.items[0]");
        revision.setAction(new Action().setType(Action.Type.MOVE).setIndex(1));

        Editor editor = new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(5_000L));

        assertFalse(aggregation.applyRevision(revision, editor));

        assertEquals(0, aggregation.getRevisions().size());
        assertEquals(0, aggregation.getEditors().size());
        assertEquals(0, aggregation.getSurveyAnswer().getHistory().getEntries().size());
        assertEquals("initial", aggregation.getSurveyAnswer().getMetadata().getModifiedBy());
    }

    @Test
    void applyRevisionSettingAFieldToItsCurrentValueIsNotRecorded() {
        SurveyAnswer surveyAnswer = createSurveyAnswer();
        JSONObject section = new JSONObject();
        section.put("question", "same");
        surveyAnswer.getAnswer().put("section", section);
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(surveyAnswer);

        Revision revision = new Revision();
        revision.setField("section.question");
        revision.setValue("same");
        revision.setAction(new Action().setType(Action.Type.UPDATE));

        assertFalse(aggregation.applyRevision(revision, new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(5_000L))));

        assertEquals(0, aggregation.getRevisions().size());
        assertEquals(0, aggregation.getSurveyAnswer().getHistory().getEntries().size());
        assertEquals(new Date(0L), aggregation.getSurveyAnswer().getMetadata().getModificationDate());
    }

    @Test
    void applyRevisionThatChangesTheAnswerReturnsTrue() {
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(createSurveyAnswer());

        Revision revision = new Revision();
        revision.setField("section.question");
        revision.setValue("new");
        revision.setAction(new Action().setType(Action.Type.ADD));

        assertTrue(aggregation.applyRevision(revision, new Editor()
                .setUser("editor@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(5_000L))));
    }

    @Test
    void addEditorTreatsTheSamePersonInADifferentRoleAsADistinctEditor() {
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(createSurveyAnswer());
        aggregation.getEditors().clear();

        aggregation.addEditor(new Editor()
                .setUser("alice@example.org")
                .setRole("contributor")
                .setUpdateDate(new Date(10_000L)));
        aggregation.addEditor(new Editor()
                .setUser("alice@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(12_000L)));

        assertEquals(2, aggregation.getEditors().size());
    }

    /**
     * With more than one editor recorded, {@code updateHistory} joins them into {@code modifiedBy}.
     */
    @Test
    void updateHistoryJoinsMultipleEditorsIntoModifiedBy() {
        SurveyAnswer surveyAnswer = createSurveyAnswer();
        SurveyAnswerRevisionsAggregation aggregation = new SurveyAnswerRevisionsAggregation(surveyAnswer);

        Revision revision = new Revision();
        revision.setField("section.question");
        revision.setValue("updated");
        revision.setAction(new Action().setType(Action.Type.ADD));

        aggregation.applyRevision(revision, new Editor()
                .setUser("alice@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(10_000L)));
        Revision bobRevision = new Revision();
        bobRevision.setField("section.question");
        bobRevision.setValue("updated by bob");
        bobRevision.setAction(new Action().setType(Action.Type.UPDATE));
        aggregation.applyRevision(bobRevision, new Editor()
                .setUser("bob@example.org")
                .setRole("manager")
                .setUpdateDate(new Date(12_000L)));

        assertEquals("alice@example.org,bob@example.org", surveyAnswer.getMetadata().getModifiedBy());
        assertEquals(12_000L, surveyAnswer.getHistory().getEntries().getLast().getTime());
    }

    private SurveyAnswer createSurveyAnswer() {
        SurveyAnswer surveyAnswer = new SurveyAnswer();
        surveyAnswer.setMetadata(new Metadata());
        surveyAnswer.getMetadata().setModifiedBy("initial");
        surveyAnswer.getMetadata().setModificationDate(new Date(0L));
        surveyAnswer.setAnswer(new JSONObject());
        return surveyAnswer;
    }
}

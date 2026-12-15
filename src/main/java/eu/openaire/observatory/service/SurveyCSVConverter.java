/*
 * Copyright 2021-2026 OpenAIRE AMKE
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * https://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.openaire.observatory.service;

import eu.openaire.observatory.CsvBuilder;
import eu.openaire.observatory.datasets.ExternalValueProvider;
import eu.openaire.observatory.domain.*;
import eu.openaire.observatory.utils.FieldKinds;
import gr.uoa.di.madgik.catalogue.ui.domain.FieldType;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import gr.uoa.di.madgik.catalogue.ui.domain.Section;
import gr.uoa.di.madgik.catalogue.ui.domain.StyledString;
import gr.uoa.di.madgik.catalogue.ui.domain.UiField;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import jakarta.validation.constraints.NotNull;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.JSONValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class SurveyCSVConverter implements CSVConverter {

    private static final Logger logger = LoggerFactory.getLogger(SurveyCSVConverter.class);

    private static final String DELIMITER_PRIMARY = "\t";
    private static final String DELIMITER_SECONDARY = ";";
    private static final String JOINING_SYMBOL = "->";
    private static final String DOUBLE_QUOTE_ENCODED = "%22";
    private static final String PAUSED_TAG = "(Paused) ";
    private static final String EXTERNAL_TAG = "(External) ";

    private final ModelService modelService;
    private final SurveyService surveyService;
    private final StakeholderService stakeholderService;
    private final UserService userService;
    private final ExternalValueProvider externalValueProvider;

    private CsvBuilder csvBuilder;

    public SurveyCSVConverter(ModelService modelService,
                              SurveyService surveyService,
                              StakeholderService stakeholderService,
                              UserService userService,
                              ExternalValueProvider externalValueProvider) {
        this.modelService = modelService;
        this.surveyService = surveyService;
        this.stakeholderService = stakeholderService;
        this.userService = userService;
        this.externalValueProvider = externalValueProvider;
    }

    private String[][] csvToTable(String data) {
        String[] rows = data.split("\n");
        String[][] table = new String[rows.length][];

        for (int i = 0; i < rows.length; i++) {
            table[i] = rows[i].split(DELIMITER_PRIMARY);
        }
        return table;
    }

    @Override
    public List<?> ingestFromCSV(String modelId, String data) {
        Model model = modelService.get(modelId);

        String[][] csvData = csvToTable(data);
        List<SurveyAnswer> surveyAnswers = new ArrayList<>();

        String[] headers = csvData[0];
        for (int i = 1; i < csvData.length; i++) { // for each row (except first)
            Model survey = modelService.get(modelId);
            SurveyAnswer surveyAnswer = new SurveyAnswer();
            surveyAnswer.setSurveyId(modelId);
            surveyAnswer.setType(survey.getType());
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            Metadata metadata = new Metadata(authentication);
            Date creationDate = metadata.getCreationDate();
            surveyAnswer.setMetadata(metadata);
            surveyAnswer.getHistory().addEntry(User.getId(authentication), Roles.Administrative.ADMINISTRATOR.getRoleName(), "", creationDate, History.HistoryAction.CREATED);

            Map<String, List<UiField>> keyToFields = new TreeMap<>();
            for (List<UiField> fieldsToLeaf : getSectionFieldsList(model.getSections(), null)) {
                keyToFields.put(getKey(fieldsToLeaf), fieldsToLeaf);
            }
            surveyAnswer.getHistory().addEntry(User.getId(authentication), Roles.Administrative.ADMINISTRATOR.getRoleName(), "", creationDate, History.HistoryAction.CREATED);

            for (int j = 0; j < csvData[i].length; j++) { // for each column (csv headers)
                if (csvData[i][j] != null && !csvData[i][j].equals("") && keyToFields.containsKey(headers[j])) {
                    List<UiField> fieldList = keyToFields.get(headers[j]);
                    JSONObject subAnswer = surveyAnswer.getAnswer();
                    if (fieldList != null) {
                        for (int f = 0; f < fieldList.size() - 1; f++) {
                            if (subAnswer.containsKey(fieldList.get(f).getName())) {
                                subAnswer = (JSONObject) subAnswer.get(fieldList.get(f).getName());
                            } else {
                                JSONObject node = new JSONObject();
                                subAnswer.put(fieldList.get(f).getName(), node);
                                subAnswer = (JSONObject) subAnswer.get(fieldList.get(f).getName());
                            }
                        }
                        subAnswer.put(fieldList.get(fieldList.size() - 1).getName(), csvData[i][j]);
                    } else {
                        subAnswer.put(csvData[i][j], csvData[i][j]);
                    }
                } else {
                    switch (headers[j]) {
                        case "Stakeholder Id":
                            surveyAnswer.setStakeholderId(csvData[i][j]);
                            break;
                        default:
                            break;
                    }
                }
            }
            surveyAnswers.add(surveyAnswer);
            logger.info("Importing survey answer for stakeholder [{}]", surveyAnswer.getStakeholderId());

            // TODO: create metadata and history entries
            surveyAnswer.setMetadata(new Metadata());

        }
        return surveyAnswers;
    }

    @Override
    public String convertToCSV(String modelId, boolean includeSensitiveData, boolean validatedOnly, Date from, Date to) {
        Model model = modelService.get(modelId);
        List<List<UiField>> fieldHierarchy = getFieldHierarchy(model);

        List<SurveyAnswer> answerSet = getSurveyAnswers(model, validatedOnly, from, to);
        int index = 0;
        List<String> creationDates = answerSet
                .stream()
                .map(a -> a.getMetadata().getCreationDate().toString())
                .toList();
        List<String> stakeholderIds = answerSet
                .stream()
                .map(SurveyAnswer::getStakeholderId)
                .toList();
        List<String> stakeholderNames = answerSet
                .stream()
                .map(a -> stakeholderService.get(a.getStakeholderId()).getName())
                .toList();

        this.csvBuilder = new CsvBuilder();
        this.csvBuilder.addColumn("Creation Date", creationDates);
        this.csvBuilder.addColumn("Stakeholder Id", stakeholderIds);
        this.csvBuilder.addColumn("Stakeholder Names", stakeholderNames);

        if (includeSensitiveData) {
            List<String> contributorInfo = answerSet.stream().map(this::getContributorsInfo).toList();
            this.csvBuilder.addColumn("Edited By", contributorInfo);
        }

        for (SurveyAnswer surveyAnswer : answerSet) {
            JSONObject answer = surveyAnswer.getAnswer();
            for (List<UiField> fieldsToLeaf : fieldHierarchy) {
                createValues(null, fieldsToLeaf, answer, index, null);
            }
            index++;
        }

        return this.csvBuilder.toCsv();
    }

    @Override
    public String convertExternalToCSV(String modelId, String year, boolean validatedOnly) {
        Model model = modelService.get(modelId);
        List<List<UiField>> externalFields = getFieldHierarchy(model)
                .stream()
                .filter(SurveyCSVConverter::isExternal)
                .toList();

        // one row per stakeholder, answered or not: the values come from the external source, not the answers.
        // Only validated-only reads the answers, to keep the stakeholders whose latest answer is validated.
        List<Stakeholder> stakeholders = stakeholderService.getWithFilter("type", model.getType())
                .stream()
                .filter(sh -> !validatedOnly || isIncluded(surveyService.getLatest(model.getId(), sh.getId()), true))
                .sorted(Comparator.comparing(Stakeholder::getName, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        // a local builder, so that concurrent exports do not share it
        CsvBuilder builder = new CsvBuilder();
        builder.addColumn("Stakeholder Id", stakeholders.stream().map(sh -> orEmpty(sh.getId())).toList());
        builder.addColumn("Stakeholder Names", stakeholders.stream().map(sh -> orEmpty(sh.getName())).toList());
        builder.addColumn("Country", stakeholders.stream().map(sh -> orEmpty(sh.getCountry())).toList());

        Set<String> headers = new HashSet<>();
        for (List<UiField> fieldsToLeaf : externalFields) {
            UiField leaf = fieldsToLeaf.get(fieldsToLeaf.size() - 1);
            Map<String, String> values = externalValueProvider.getValues(leaf.getName(), year);
            if (values.isEmpty()) {
                if (logger.isDebugEnabled()) {
                    logger.debug("No external values for '{}' of model [{}] in year {}.",
                            leaf.getName(), modelId, year);
                }
            }
            String header = externalHeader(fieldsToLeaf);
            // labels are not unique, the field name keeps the column apart
            if (!headers.add(header)) {
                header = String.format("%s (%s)", header, leaf.getName());
                headers.add(header);
            }
            // the values are keyed by upper case country codes, the stakeholders' codes are not normalised
            builder.addColumn(header, stakeholders.stream()
                    .map(sh -> sh.getCountry() == null ? "" : orEmpty(values.get(sh.getCountry().toUpperCase(Locale.ROOT))))
                    .toList());
        }
        return builder.toCsv();
    }

    // a question is external when it or any of its parents is, even when paused or deprecated
    private static boolean isExternal(List<UiField> fieldsToLeaf) {
        return fieldsToLeaf.stream().anyMatch(field -> FieldKinds.EXTERNAL.equals(field.getKind()));
    }

    // same header as the full export, so that the two files can be compared
    private static String externalHeader(List<UiField> fieldsToLeaf) {
        String kind = null;
        List<String> labels = new ArrayList<>();
        for (UiField field : fieldsToLeaf) {
            kind = inactiveKind(kind, field);
            labels.add(field.getLabel() != null && field.getLabel().getText() != null
                    ? field.getLabel().getText()
                    : field.getName());
        }
        int last = labels.size() - 1;
        labels.set(last, tagOf(kind) + labels.get(last));
        return String.join(JOINING_SYMBOL, labels);
    }

    private static String orEmpty(String value) {
        return value != null ? value : "";
    }

    private List<SurveyAnswer> getSurveyAnswers(Model model, boolean validatedOnly, Date from, Date to) {
        boolean withinRange = from != null && to != null;
        Comparator<SurveyAnswer> comparator = Comparator.comparing(a ->
        {
            Date date;
            if (a.getMetadata() != null && a.getMetadata().getCreationDate() != null) {
                date = a.getMetadata().getCreationDate();
            } else if (a.getMetadata() != null && a.getMetadata().getModificationDate() != null) {
                date = a.getMetadata().getModificationDate();
            } else {
                date = new Date();
            }
            return date;
        });

        // one row per stakeholder: latest answer, validated-only, then date range (only if both dates given)
        return stakeholderService.getWithFilter("type", model.getType()).stream()
                .map(sh -> surveyService.getLatest(model.getId(), sh.getId()))
                .filter(a -> isIncluded(a, validatedOnly))
                .filter(a -> !withinRange || isWithin(a, from, to))
                .sorted(comparator)
                .toList();
    }

    /**
     * The validated-only rule shared by every export: a stakeholder's latest answer is kept when it exists
     * and, if only validated answers are asked for, when it is validated.
     */
    private static boolean isIncluded(SurveyAnswer latestAnswer, boolean validatedOnly) {
        return latestAnswer != null && (!validatedOnly || latestAnswer.isValidated());
    }

    private boolean isWithin(SurveyAnswer answer, Date from, Date to) {
        Date creationDate = answer.getMetadata().getCreationDate();
        return !creationDate.before(from) && !creationDate.after(to);
    }

    private String getContributorsInfo(SurveyAnswer answer) {
        Set<String> contributorIds = answer.getHistory().getEntries()
                .stream()
                .map(history ->
                        !history.getAction().equals(History.HistoryAction.CREATED) ? history.getEditors() : null)
                .filter(Objects::nonNull)
                .flatMap(editor -> editor.stream().map(Editor::getUser))
                .collect(Collectors.toSet());
        return contributorIds
                .stream()
                .map(userService::getUser)
                .map(user -> String.format("%s (%s)", user.getFullname(), user.getId()))
                .collect(Collectors.joining(DELIMITER_SECONDARY));
    }

    private List<UiField> sortFieldList(@NotNull List<UiField> fieldList) {
        Comparator<UiField> orderComparator = Comparator.comparing(f -> f.getForm().getDisplay().getOrder());
        return fieldList
                .stream()
                .sorted(orderComparator)
                .toList();
    }

    private List<List<UiField>> getFieldHierarchy(Model model) {
        return new LinkedList<>(getSectionFieldsList(model.getSections(), null));
    }

    private List<List<UiField>> getSectionFieldsList(List<Section> sections, List<UiField> existingFields) {
        List<List<UiField>> fields = new LinkedList<>();

        for (Section section : sections) {
            if (section.getSubSections() != null) {
                List<UiField> keepHierarchy = new LinkedList<>();
                if (existingFields != null) {
                    keepHierarchy.addAll(existingFields);
                }
                UiField falseField = new UiField();
                falseField.setName(section.getName());
                falseField.setId(section.getId());
                falseField.setLabel(StyledString.of(section.getName()));
                keepHierarchy.add(falseField);
                fields.addAll(getSectionFieldsList(section.getSubSections(), keepHierarchy));
            }
            if (section.getFields() != null) {
                List<UiField> sortedFields = sortFieldList(section.getFields());
                for (UiField field : sortedFields) {
                    if (field.isDeprecated())
                        logger.info("Field '{}' is deprecated.", field.getName());
                    fields.addAll(fieldsToLeaf(new LinkedList<>(existingFields), field));
                }
            }
        }
        return fields;
    }

    private List<List<UiField>> fieldsToLeaf(List<UiField> leafFieldList, UiField current) {
        List<List<UiField>> allLeafFieldLists = new LinkedList<>();
        if (leafFieldList == null) {
            leafFieldList = new LinkedList<>();
        }
        leafFieldList.add(current);
        if (current.getSubFields() != null && !current.getSubFields().isEmpty()) {
            if (current.getSubFields() != null) {
                List<UiField> currentSortedFields = sortFieldList(current.getSubFields());
                for (UiField field : currentSortedFields) {
                    List<UiField> list = new LinkedList<>(leafFieldList);
//                list.add(field);
                    allLeafFieldLists.addAll(fieldsToLeaf(list, field));
                }
            }
        } else {
            if (!leafFieldList.isEmpty()) {
                allLeafFieldLists.add(leafFieldList);
            }
        }
        return allLeafFieldLists;
    }

    private String getKey(List<UiField> fieldsToLeaf) {
        String key = "";

        for (UiField field : fieldsToLeaf) {
            String label = field.getLabel().getText();
            if (label == null) {
                label = field.getName();
            }
            key = String.format("%s%s%s", key, JOINING_SYMBOL, label);
        }

        if (key.startsWith(JOINING_SYMBOL)) {
            key = key.replaceFirst(JOINING_SYMBOL, "");
        }
        return key;
    }

    /**
     * Adds the answer values of a column to the csv. The column header is the labels of the fields joined,
     * with a "(Paused) " or "(External) " tag before the last label when the question or any of its parents
     * is paused or external.
     *
     * @param key the header built so far
     * @param fieldsToLeaf the fields from the current level down to the answered question
     * @param answer the answer of the current level
     * @param index the row of the answer
     * @param kind the paused or external kind inherited from the parents, or null
     */
    private void createValues(String key, List<UiField> fieldsToLeaf, JSONObject answer, int index, String kind) {
        List values = new LinkedList<>();
        if (key == null) {
            key = "";
        }
        Object temp = null;
        if (answer != null) {
            temp = JSONValue.parse(answer.toJSONString());
        }
        UiField leaf = fieldsToLeaf.get(fieldsToLeaf.size() - 1);
        for (UiField field : fieldsToLeaf) {
            if (field.isDeprecated())
                return;
            kind = inactiveKind(kind, field);
            String label;
            if (field.getLabel() != null && field.getLabel().getText() != null) {
                label = field.getLabel().getText();
            } else {
                label = field.getName();
            }
            if (field == leaf) {
                label = tagOf(kind) + label;
            }
            key = String.format("%s%s%s", key, JOINING_SYMBOL, label);

            if (temp instanceof JSONObject && ((JSONObject) temp).containsKey(field.getName())) {
                temp = ((JSONObject) temp).get(field.getName());
                if (field.getTypeInfo().isMultiplicity() && field.getTypeInfo().getType() == FieldType.composite && temp != null) {
                    for (Object item : (JSONArray) temp) {
                        createValues(key, fieldsToLeaf.subList(fieldsToLeaf.indexOf(field) + 1, fieldsToLeaf.size()), (JSONObject) item, index, kind);
                    }
                    return;
                }
            } else if (temp instanceof JSONArray) {
                temp = ((JSONArray) temp);
            } else {
                temp = null;
            }
        }

        if (temp != null) {
            if (fieldsToLeaf.get(fieldsToLeaf.size() - 1).getTypeInfo().isMultiplicity()) {
                for (Object item : (JSONArray) temp) {
                    if (item instanceof String) { // Filter out problematic data
                        values.add(item);
                    }
                }
            } else {
                values.add(temp);
            }
        }
        if (key.startsWith(JOINING_SYMBOL)) {
            key = key.replaceFirst(JOINING_SYMBOL, "");
        }
        this.csvBuilder.addValue(key, index, values.isEmpty() ? null : values);
    }

    // paused wins over external
    private static String inactiveKind(String current, UiField field) {
        if (FieldKinds.PAUSED.equals(current) || FieldKinds.PAUSED.equals(field.getKind())) return FieldKinds.PAUSED;
        if (FieldKinds.EXTERNAL.equals(current) || FieldKinds.EXTERNAL.equals(field.getKind())) return FieldKinds.EXTERNAL;
        return null;
    }

    private static String tagOf(String kind) {
        if (FieldKinds.PAUSED.equals(kind)) return PAUSED_TAG;
        if (FieldKinds.EXTERNAL.equals(kind)) return EXTERNAL_TAG;
        return "";
    }
}

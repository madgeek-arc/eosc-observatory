/*
 * Copyright 2021-2026 OpenAIRE AMKE
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.openaire.observatory.service;

import java.util.Date;
import java.util.List;

public interface CSVConverter {

    String convertToCSV(String modelId, boolean includeSensitiveData, boolean validatedOnly, Date from, Date to);

    /**
     * Creates a csv with only the external questions of a model, filled with the values of their external source.
     *
     * @param modelId       the survey model
     * @param year          the data year of the values
     * @param validatedOnly keep only the stakeholders whose latest answer to the model is validated,
     *                      as in {@link #convertToCSV}; otherwise every stakeholder, answered or not
     */
    String convertExternalToCSV(String modelId, String year, boolean validatedOnly);

    List<?> ingestFromCSV(String modelId, String data);

}

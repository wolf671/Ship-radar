package com.shipradar.ask.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.language.api.LanguageProvider;
import java.util.List;

/**
 * @param rows texts, numbers, booleans and nulls, in the order of the columns
 * @param truncated whether the row limit cut the result
 * @param dataOrigins every origin in the views that were read, also when the rows are totals
 */
public record AskAnswer(String question, String sql, String explanation, List<String> columns, List<List<Object>> rows,
        boolean truncated, List<DataOrigin> dataOrigins, LanguageProvider provider) {
}

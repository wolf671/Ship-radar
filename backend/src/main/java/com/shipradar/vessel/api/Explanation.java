package com.shipradar.vessel.api;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.language.api.LanguageProvider;

/** @param modelVersion of the score that it explains */
public record Explanation(int mmsi, String explanation, LanguageProvider provider, String modelVersion,
        DataOrigin dataOrigin) {
}

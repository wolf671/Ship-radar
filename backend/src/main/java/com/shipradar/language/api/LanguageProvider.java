package com.shipradar.language.api;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Who wrote a text or a query. TEMPLATE stands for fixed texts and keyword rules. */
public enum LanguageProvider {
    @JsonProperty("anthropic") ANTHROPIC,
    @JsonProperty("template") TEMPLATE
}

package com.shipradar.language.application;

import com.shipradar.language.api.LanguageProvider;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import java.util.List;

/** The language endpoints of ml. Everything they return is untrusted text. */
public interface LanguageModel {

    int MAX_NEWS = 10;

    record Sentence(String explanation, LanguageProvider provider) {
    }

    /** @param domain of the website, or null */
    record Headline(String id, String title, String domain) {
    }

    /** @param locations port locodes and chokepoint ids */
    record Tags(String id, boolean relevant, List<String> locations, String category, double severity) {
    }

    record TaggedNews(List<Tags> results, LanguageProvider provider) {
    }

    /** @param sql null when there is no query. The explanation then says why */
    record SqlDraft(String sql, String explanation, LanguageProvider provider) {
    }

    Sentence explain(int mmsi, String name, String destination, RiskScore score) throws MlUnavailableException;

    /** @return one result per headline, in the same order. @param headlines at most {@link #MAX_NEWS} */
    TaggedNews tag(List<Headline> headlines) throws MlUnavailableException;

    /** @param views the views that the query may read, with their columns */
    SqlDraft draftSql(String question, String views, List<String> functions) throws MlUnavailableException;
}

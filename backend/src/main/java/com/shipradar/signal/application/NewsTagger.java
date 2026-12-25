package com.shipradar.signal.application;

import com.shipradar.language.application.LanguageModel;
import com.shipradar.language.application.LanguageModel.Headline;
import com.shipradar.language.application.LanguageModel.TaggedNews;
import com.shipradar.language.application.LanguageModel.Tags;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import com.shipradar.signal.application.SignalStore.NewsTag;
import com.shipradar.signal.domain.SignalEvent;
import com.shipradar.signal.domain.SignalType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Lets ml tag news headlines. An LLM sees each headline once. While ml is down, the keyword rules of the source stay. */
@Component
class NewsTagger {

    private static final Logger log = LoggerFactory.getLogger(NewsTagger.class);

    private final SignalStore store;
    private final LanguageModel ml;

    NewsTagger(SignalStore store, LanguageModel ml) {
        this.store = store;
        this.ml = ml;
    }

    SignalBatch tag(String source, SignalBatch batch) {
        List<SignalEvent> news = batch.events().stream().filter(e -> e.type() == SignalType.NEWS).toList();
        if (news.isEmpty()) {
            return batch;
        }
        Map<String, NewsTag> tags =
                new HashMap<>(store.llmTags(source, news.stream().map(SignalEvent::externalId).toList()));
        List<SignalEvent> fresh = news.stream().filter(e -> !tags.containsKey(e.externalId())).toList();
        try {
            for (int from = 0; from < fresh.size(); from += LanguageModel.MAX_NEWS) {
                ask(fresh.subList(from, Math.min(from + LanguageModel.MAX_NEWS, fresh.size())), tags);
            }
        } catch (MlUnavailableException e) {
            log.warn("News keep their keyword tags: {}", e.getMessage());
        }
        return new SignalBatch(batch.events().stream().map(e -> tagged(e, tags.get(e.externalId()))).toList(),
                batch.portDays(), batch.complete());
    }

    private void ask(List<SignalEvent> events, Map<String, NewsTag> tags) {
        List<Headline> headlines = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            headlines.add(new Headline(String.valueOf(i + 1), events.get(i).title(),
                    (String) events.get(i).payload().get("domain")));
        }
        TaggedNews answer = ml.tag(headlines);
        for (int i = 0; i < events.size(); i++) {
            Tags t = answer.results().get(i);
            tags.put(events.get(i).externalId(), new NewsTag(t.relevant() ? t.severity() : 0, first(t, true),
                    first(t, false), t.relevant(), t.category(), answer.provider()));
        }
    }

    /** Port locodes are in capitals, chokepoint ids are not. */
    private static String first(Tags tags, boolean port) {
        return tags.locations().stream().filter(id -> Character.isUpperCase(id.charAt(0)) == port).findFirst()
                .orElse(null);
    }

    private static SignalEvent tagged(SignalEvent e, NewsTag tag) {
        if (tag == null) {
            return e;
        }
        Map<String, Object> payload = new LinkedHashMap<>(e.payload());
        payload.put("tags", Map.of("relevant", tag.relevant(), "category", tag.category(), "provider", tag.provider()));
        return new SignalEvent(e.type(), e.externalId(), tag.severity(), e.title(), e.lat(), e.lon(), tag.locode(),
                tag.chokepoint(), e.validFrom(), e.validTo(), payload, e.origin());
    }
}

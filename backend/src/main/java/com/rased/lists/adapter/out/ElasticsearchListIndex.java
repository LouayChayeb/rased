package com.rased.lists.adapter.out;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.indices.update_aliases.Action;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListIndex;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

/**
 * Elasticsearch implementation of {@link ListIndex}.
 *
 * <p>Names: one index per version, {@code list-entries-ofac_sdn-v3}; an alias per source, {@code
 * list-entries-ofac_sdn-current}; and {@code list-entries-current} over the current index of every
 * source. Moving an alias is one atomic request, so a search never sees half a switch.
 *
 * <p>Each document holds the names as written (full-text field), plus the normalised tokens and
 * spelling keys of every name and alias (exact-match fields), so the week 2 candidate search can
 * combine fuzzy text matching with key lookups. No Elasticsearch plugins are needed.
 */
@Component
class ElasticsearchListIndex implements ListIndex {

    static final String ALL_CURRENT = "list-entries-current";
    private static final int BULK_SIZE = 1000;

    private final ElasticsearchClient client;
    private final NameNormalizer normalizer = new NameNormalizer();

    ElasticsearchListIndex(ElasticsearchClient client) {
        this.client = client;
    }

    static String indexName(ListVersion version) {
        return "list-entries-" + version.source().name().toLowerCase(Locale.ROOT) + "-v"
                + version.versionId().sequence();
    }

    static String currentAlias(ListSource source) {
        return "list-entries-" + source.name().toLowerCase(Locale.ROOT) + "-current";
    }

    @Override
    public long build(ListVersion version, List<ListEntry> entries) {
        String index = indexName(version);
        try {
            if (client.indices().exists(e -> e.index(index)).value()) {
                client.indices().delete(d -> d.index(index));
            }
            createIndex(index);
            for (int from = 0; from < entries.size(); from += BULK_SIZE) {
                bulkIndex(index, version, entries.subList(from, Math.min(from + BULK_SIZE, entries.size())));
            }
            client.indices().refresh(r -> r.index(index));
            return client.count(c -> c.index(index)).count();
        } catch (IOException e) {
            throw new UncheckedIOException("indexing " + version.versionId() + " failed", e);
        }
    }

    @Override
    public boolean exists(ListVersion version) {
        try {
            return client.indices().exists(e -> e.index(indexName(version))).value();
        } catch (IOException e) {
            throw new UncheckedIOException("checking the index of " + version.versionId() + " failed", e);
        }
    }

    @Override
    public String searchIndex(ListVersion version) {
        return indexName(version);
    }

    @Override
    public void switchCurrent(ListVersion version) {
        String index = indexName(version);
        String sourceAlias = currentAlias(version.source());
        try {
            var actions = new ArrayList<Action>();
            for (String old : indicesWithAlias(sourceAlias)) {
                actions.add(Action.of(a -> a.remove(r -> r.index(old).alias(sourceAlias))));
                actions.add(Action.of(a -> a.remove(r -> r.index(old).alias(ALL_CURRENT))));
            }
            actions.add(Action.of(a -> a.add(ad -> ad.index(index).alias(sourceAlias))));
            actions.add(Action.of(a -> a.add(ad -> ad.index(index).alias(ALL_CURRENT))));
            client.indices().updateAliases(u -> u.actions(actions));
        } catch (IOException e) {
            throw new UncheckedIOException("switching alias to " + index + " failed", e);
        }
    }

    /** Index names the alias points to now (empty before the first switch). */
    Set<String> indicesWithAlias(String alias) throws IOException {
        if (!client.indices().existsAlias(e -> e.name(alias)).value()) {
            return Set.of();
        }
        return client.indices().getAlias(g -> g.name(alias)).aliases().keySet();
    }

    private void createIndex(String index) throws IOException {
        client.indices()
                .create(c -> c.index(index)
                        .settings(s -> s.numberOfShards("1")
                                .numberOfReplicas("0") // single node: a replica could never be placed
                                .analysis(a -> a.analyzer(
                                        "name_text",
                                        an -> an.custom(
                                                cu -> cu.tokenizer("standard").filter("lowercase", "asciifolding")))))
                        .mappings(m -> m.dynamic(co.elastic.clients.elasticsearch._types.mapping.DynamicMapping.Strict)
                                .properties("entry_ref", p -> p.keyword(k -> k))
                                .properties("list_version", p -> p.keyword(k -> k))
                                .properties("entity_type", p -> p.keyword(k -> k))
                                .properties("primary_name", p -> p.keyword(k -> k.index(false)))
                                .properties("names", p -> p.text(t -> t.analyzer("name_text")))
                                .properties("tokens", p -> p.keyword(k -> k))
                                .properties("keys", p -> p.keyword(k -> k))
                                .properties("birth_year", p -> p.integer(i -> i))
                                .properties("nationalities", p -> p.keyword(k -> k))));
    }

    private void bulkIndex(String index, ListVersion version, List<ListEntry> entries) throws IOException {
        var bulk = new BulkRequest.Builder();
        for (ListEntry e : entries) {
            Map<String, Object> doc = document(version, e);
            bulk.operations(op -> op.index(i -> i.index(index).id(e.sourceRef()).document(doc)));
        }
        BulkResponse response = client.bulk(bulk.build());
        if (response.errors()) {
            long failed =
                    response.items().stream().filter(i -> i.error() != null).count();
            throw new IllegalStateException(failed + " documents failed to index into " + index);
        }
    }

    private Map<String, Object> document(ListVersion version, ListEntry e) {
        var names = new ArrayList<String>();
        names.add(e.primaryName());
        names.addAll(e.aliases());
        Set<String> tokens = new TreeSet<>();
        Set<String> keys = new TreeSet<>();
        for (String name : names) {
            NormalizedName n = normalizer.normalize(name);
            tokens.addAll(n.tokens());
            keys.addAll(n.spellingKeys());
        }
        var doc = new LinkedHashMap<String, Object>();
        doc.put("entry_ref", e.sourceRef());
        doc.put("list_version", version.versionId().toString());
        doc.put("entity_type", e.type().name());
        doc.put("primary_name", e.primaryName());
        doc.put("names", names);
        doc.put("tokens", List.copyOf(tokens));
        doc.put("keys", List.copyOf(keys));
        e.birthYear().ifPresent(y -> doc.put("birth_year", y));
        doc.put("nationalities", e.nationalities());
        return doc;
    }
}

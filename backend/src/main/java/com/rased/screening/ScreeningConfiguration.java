package com.rased.screening;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.rased.screening.adapter.out.CandidateSearches;
import com.rased.screening.adapter.out.JdbcDecisionStore;
import com.rased.screening.adapter.out.ScreeningProperties;
import com.rased.screening.adapter.out.YamlScoringRules;
import com.rased.screening.domain.MatchScorer;
import com.rased.screening.port.CandidateSearch;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Spring wiring for the screening module. Plain domain classes and wrappers are registered here. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ScreeningProperties.class)
class ScreeningConfiguration {

    @Bean
    MatchScorer matchScorer() {
        return new MatchScorer(YamlScoringRules.fromClasspath());
    }

    /** Decisions for channels and other consumers; key = payment id (ADR-0008). */
    @Bean
    NewTopic screeningDecisions() {
        return TopicBuilder.name(JdbcDecisionStore.DECISIONS_TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }

    /** Elasticsearch search behind a timeout and a circuit breaker (US-11). */
    @Bean
    CandidateSearch candidateSearch(ElasticsearchClient client, ScreeningProperties properties, MeterRegistry meters) {
        return CandidateSearches.resilientElasticsearch(client, properties, meters);
    }
}

package com.rased;

import co.elastic.clients.transport.rest5_client.low_level.Rest5ClientBuilder;
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManagerBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.elasticsearch.autoconfigure.Rest5ClientBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Size of the Elasticsearch connection pool, shared by screening and list indexing.
 *
 * <p>The client's default is 10 connections to the node. Screening sends one search per party, so
 * at 100 payments a second with searches of 30-50 ms on a busy machine, more than 10 searches are
 * often in flight. The rest wait for a free connection, and that wait counts against the 100 ms
 * search time limit: the payment is held as SCREENING_UNAVAILABLE although Elasticsearch itself
 * answered in time, and enough of those open the circuit breaker for everyone (load test, T-6.1).
 */
@Configuration(proxyBeanMethods = false)
class ElasticsearchPool {

    @Bean
    Rest5ClientBuilderCustomizer elasticsearchPoolSize(@Value("${rased.elasticsearch.max-connections:64}") int max) {
        return new Rest5ClientBuilderCustomizer() {
            @Override
            public void customize(Rest5ClientBuilder builder) {
                // Pool size is set on the connection manager below.
            }

            @Override
            public void customize(PoolingAsyncClientConnectionManagerBuilder connectionManager) {
                connectionManager.setMaxConnPerRoute(max).setMaxConnTotal(max);
            }
        };
    }
}

package com.rased;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.elasticsearch.ElasticsearchContainer;

/** Real single-node Elasticsearch in Docker, same version and settings as docker-compose.yml. */
@TestConfiguration(proxyBeanMethods = false)
public class ElasticsearchTestcontainer {

    public static final String IMAGE = "docker.elastic.co/elasticsearch/elasticsearch:9.5.6";

    @Bean
    @ServiceConnection
    ElasticsearchContainer elasticsearch() {
        return new ElasticsearchContainer(IMAGE)
                .withEnv("xpack.security.enabled", "false")
                .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m");
    }
}

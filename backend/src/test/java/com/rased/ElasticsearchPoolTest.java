package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManagerBuilder;
import org.junit.jupiter.api.Test;

class ElasticsearchPoolTest {

    @Test
    void poolSize_isRaisedFromTheClientDefaultOfTen() throws Exception {
        var builder = PoolingAsyncClientConnectionManagerBuilder.create();
        new ElasticsearchPool().elasticsearchPoolSize(64).customize(builder);

        try (var manager = builder.build()) {
            assertThat(manager.getDefaultMaxPerRoute()).isEqualTo(64);
            assertThat(manager.getMaxTotal()).isEqualTo(64);
        }
    }
}

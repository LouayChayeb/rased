package com.rased.lists;

import com.rased.lists.domain.ListParser;
import com.rased.lists.domain.OfacSdnParser;
import com.rased.lists.domain.UnConsolidatedParser;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Spring wiring for the lists module. The parsers are plain domain classes, registered here. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConfigurationPropertiesScan
class ListsConfiguration {

    @Bean
    ListParser ofacSdnParser() {
        return new OfacSdnParser();
    }

    @Bean
    ListParser unConsolidatedParser() {
        return new UnConsolidatedParser();
    }
}

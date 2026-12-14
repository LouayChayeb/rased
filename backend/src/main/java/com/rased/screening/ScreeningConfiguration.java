package com.rased.screening;

import com.rased.screening.adapter.out.YamlScoringRules;
import com.rased.screening.domain.MatchScorer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Spring wiring for the screening module. The scorer is a plain domain class, registered here. */
@Configuration(proxyBeanMethods = false)
class ScreeningConfiguration {

    @Bean
    MatchScorer matchScorer() {
        return new MatchScorer(YamlScoringRules.fromClasspath());
    }
}

package com.rased.lists.adapter.out;

import com.rased.lists.domain.ListSource;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code rased.lists} (application.yml, overridable with environment variables).
 *
 * @param urls download URL per source
 * @param connectTimeout time allowed to open the connection
 * @param readTimeout time allowed for the whole download
 * @param maxFileBytes larger answers are refused (protects memory; real lists are a few MB)
 */
@ConfigurationProperties("rased.lists")
record ListsProperties(
        Map<ListSource, String> urls, Duration connectTimeout, Duration readTimeout, long maxFileBytes) {}

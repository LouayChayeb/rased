package com.rased.audit;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Spring wiring for the audit module. {@code @EnableAsync} lets {@code @ApplicationModuleListener}
 * methods run on their own thread after the publishing transaction commits.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
class AuditConfiguration {}

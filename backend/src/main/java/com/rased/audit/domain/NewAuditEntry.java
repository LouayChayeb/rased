package com.rased.audit.domain;

import java.time.Instant;

/** What to record, before it gets its place and hash in the chain. */
public record NewAuditEntry(
        String eventType,
        String actor,
        Instant at,
        String listVersion,
        String ruleVersion,
        String modelVersion,
        String payload) {}

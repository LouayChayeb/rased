package com.rased.cases.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when someone clears or escalates a case (AC-US-14.2); the audit module records it.
 * The comment itself stays in the cases tables (it may be deleted with the case after the
 * retention period, ADR-0005); the audit keeps its SHA-256, which proves what was written.
 *
 * @param caseId the case
 * @param paymentId the held payment
 * @param actionId the action
 * @param action {@code CLEAR} or {@code ESCALATE}
 * @param actor username of who did it
 * @param risky whether it needs a second person's approval
 * @param newStatus the case status afterwards
 * @param commentSha256 hex SHA-256 of the comment as stored
 * @param at when, UTC
 */
public record CaseActionTaken(
        UUID caseId,
        UUID paymentId,
        UUID actionId,
        String action,
        String actor,
        boolean risky,
        String newStatus,
        String commentSha256,
        Instant at) {}

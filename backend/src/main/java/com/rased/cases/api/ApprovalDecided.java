package com.rased.cases.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a supervisor approves or rejects a risky action (four-eyes). Carries both
 * people, so the audit entry shows who proposed and who approved (AC-US-15.3).
 *
 * @param approvalId the approval
 * @param caseId the case
 * @param paymentId the held payment
 * @param proposed what the maker proposed: {@code CLEAR} or {@code ESCALATE}
 * @param maker who proposed it
 * @param checker who decided (never the maker)
 * @param result {@code APPROVE} or {@code REJECT}
 * @param newStatus the case status afterwards
 * @param commentSha256 hex SHA-256 of the checker's comment
 * @param at when, UTC
 */
public record ApprovalDecided(
        UUID approvalId,
        UUID caseId,
        UUID paymentId,
        String proposed,
        String maker,
        String checker,
        String result,
        String newStatus,
        String commentSha256,
        Instant at) {}

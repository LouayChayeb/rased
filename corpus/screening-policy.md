---
title: Rased payment screening policy
access: ALL
---

# Rased payment screening policy

This is the written policy the Rased screening engine applies to every outgoing payment. It is a
demo policy for a portfolio project; the numbers come from the versioned configuration files
named in each section.

## 1 Purpose and scope

Every payment is screened before it is released. Screening checks the debtor and the creditor
against the sanctions lists in force and checks the customer's recent behaviour. A payment that
fails any check is held for a human decision. Nothing is released or blocked by the assistant:
the assistant only explains.

## 2 Fail closed

If any check cannot run in time (sanctions search, behaviour counters or anomaly model), the
payment is held with the reason SCREENING_UNAVAILABLE. A payment is never released because a
check was skipped. See ADR-0003.

## 3 Sanctions lists

## 3.1 Lists in use

Rased screens against the OFAC Specially Designated Nationals list and the UN Security Council
Consolidated List. Each list is downloaded daily at 03:00 UTC and stored as a numbered version,
for example OFAC_SDN#14. Every decision records the list versions it used, so it can be replayed
later.

## 3.2 List updates

When a new list version adds a name, counterparties paid in the last 90 days are screened again
against the new names. A match creates a case with the reason LIST_UPDATE_MATCH.

## 4 Name matching

## 4.1 How names are compared

Names are normalised first: Unicode form NFKC, lower case, accents removed, and Arabic script
transliterated to Latin. Each list name and alias is then scored with Jaro-Winkler similarity
(weight 0.60) and phonetic similarity (weight 0.40). Token-set overlap is computed and shown as
evidence, for example "3 of 3 tokens identical", but has weight 0. An exact alias in any word
order scores 1.

## 4.2 Name match hold

A final score at or above 0.66 is a hit and the payment is held with the reason
SANCTIONS_MATCH (screening/thresholds.yaml, version thresholds-v4). The threshold was chosen from
the precision and recall curve on the labelled set: recall 98.3 percent and precision 83.8
percent.

## 4.3 Secondary checks

Secondary checks can only lower a score, and only when both sides give a value. A birth year
more than 1 year away from the listed one lowers the score by 0.15. A different nationality
lowers it by 0.05. A name that shares at most one word with a longer listed name (for example one
shared first name) loses 0.35, so it cannot be a hit on its name alone. A name whose only shared
words are very common in the lists (for example Mohamed, Ali or Ibrahim) also loses 0.35, unless
the two names match word for word. Aliases that the list marks as weak (OFAC) or low quality (UN)
are shown with the entry but are not screened on their own. A lowered score below 0.66 is not a
hit.

## 5 Behaviour rules

The behaviour rules (monitoring/rules-v1.yaml) run on every payment. Their descriptions are in
the rule descriptions document. A rule that fires holds the payment with the rule's name as the
reason.

## 6 Anomaly model

An isolation forest model scores how unusual a payment is for its customer. A score at or above
0.99 holds the payment with the reason ANOMALY. The case shows the model's top reasons, for
example amountVsUsual. The model's evaluation and limits are in docs/MODEL_CARD.md.

## 7 Review of held payments

## 7.1 Risk ranking

Every hold opens a case. The alert queue shows open cases highest risk first, then oldest first.

## 7.2 Clear or escalate

An analyst clears a case (false positive, payment may go) or escalates it (suspicious). Both need
a written comment that explains the reason.

## 7.3 Four-eyes approval

Clearing a case with a risk score at or above 0.85, and every escalation, needs the approval of
a second person with the supervisor role. The person who proposed the action can never approve
it.

## 8 Suspicious activity reports

An escalated case may need a suspicious activity report to the national financial intelligence
unit. In Tunisia this is the CTAF (Commission Tunisienne des Analyses Financières). Rased can
draft a report for the analyst to edit. Rased never sends a report outside the system: an
authorised person reviews and files it.

## 9 Audit

Every decision, case action, approval and assistant answer is written to an append-only audit
log in which each entry contains the hash of the previous one. The chain is checked every night.

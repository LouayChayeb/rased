---
title: Behaviour rule descriptions (rules-v1)
access: ALL
---

# Behaviour rule descriptions (rules-v1)

The behaviour rules look at the customer's recent payments, kept as live counters. A rule that
fires holds the payment with its name as the reason. Amounts are in Tunisian dinars (TND).

## VELOCITY Too many or too large payments

VELOCITY fires when one customer sends more than 10 payments within 60 minutes, or more than
50,000 TND in total within 24 hours. Only TND payments are added up for the amount limit. Fast
bursts of payments can mean an account takeover or money being moved out quickly.

## STRUCTURING Payments kept just under the reporting limit

STRUCTURING fires when one customer sends 3 or more payments between 4,500 and 5,000 TND within
60 minutes. Splitting a large amount into payments just below a reporting limit, so that no
single payment is reported, is called structuring or smurfing. The 5,000 TND limit is an example
for this demo, not a statement of Tunisian law.

## NEW_HIGH_RISK_COUNTRY First payment to a high-risk jurisdiction

NEW_HIGH_RISK_COUNTRY fires when a customer pays a creditor in a country they have never paid
before, and that country is on the FATF list of high-risk jurisdictions subject to a call for
action. In rules-v1 these are North Korea (KP), Iran (IR) and Myanmar (MM). The FATF list
changes, so it is checked before each new rules version.

## ANOMALY Unusual for this customer

ANOMALY is not a fixed rule: it is the anomaly model's score (0 to 1). At 0.99 or above the
payment is held. The case lists the features that contributed most, such as amountVsUsual (the
amount compared with the customer's usual amounts) or isNight (sent at night).

## SCREENING_UNAVAILABLE A check could not run

SCREENING_UNAVAILABLE means a check failed or was too slow, so the payment was held without a
verdict (fail closed). It says nothing about the customer. The analyst usually clears it after
the check works again.

## LIST_UPDATE_MATCH Match after a new list version

LIST_UPDATE_MATCH means a counterparty paid in the last 90 days matches a name added by a newer
sanctions list version. The original payment already passed; the case asks whether the customer
relationship needs action.

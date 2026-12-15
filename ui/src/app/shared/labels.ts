import { IconName } from './icon';

export type Tone = 'danger' | 'warn' | 'ok' | 'accent' | 'violet' | 'neutral';

export interface Look {
  readonly label: string;
  readonly icon: IconName;
  readonly tone: Tone;
  /** Longer wording, shown on hover only. */
  readonly hint?: string;
}

/**
 * Risk at or above this needs a second person even to clear (same default as the server,
 * `rased.cases.high-risk-threshold`). The UI only uses it to colour and to warn; the server
 * decides.
 */
export const HIGH_RISK = 0.85;
const MEDIUM_RISK = 0.6;

export type RiskLevel = 'high' | 'medium' | 'low';

export function riskLevel(score: string | number): RiskLevel {
  const s = Number(score);
  return s >= HIGH_RISK ? 'high' : s >= MEDIUM_RISK ? 'medium' : 'low';
}

export const RISK_TONE: Record<RiskLevel, Tone> = { high: 'danger', medium: 'warn', low: 'ok' };

const STATUS: Record<string, Look> = {
  OPEN: { label: $localize`:@@status.open:Open`, icon: 'inbox', tone: 'accent' },
  IN_REVIEW: { label: $localize`:@@status.inReview:In review`, icon: 'eye', tone: 'accent' },
  PENDING_APPROVAL: {
    label: $localize`:@@status.pending:Awaiting 2nd person`,
    icon: 'users',
    tone: 'violet',
  },
  CLEARED: { label: $localize`:@@status.cleared:Cleared`, icon: 'shieldCheck', tone: 'ok' },
  ESCALATED: { label: $localize`:@@status.escalated:Escalated`, icon: 'arrowUp', tone: 'danger' },
  REPORT_DRAFTED: {
    label: $localize`:@@status.reported:Report drafted`,
    icon: 'filePlus',
    tone: 'danger',
  },
};

export function statusLook(status: string): Look {
  return STATUS[status] ?? { label: status, icon: 'clock', tone: 'neutral' };
}

const REASON: Record<string, Look> = {
  SANCTIONS_MATCH: {
    label: $localize`:@@reason.sanctions:Sanctions match`,
    icon: 'shieldAlert',
    tone: 'danger',
    hint: $localize`:@@reason.sanctions.hint:A name is close to an entry on a sanctions list`,
  },
  VELOCITY: {
    label: $localize`:@@reason.velocity:Velocity`,
    icon: 'zap',
    tone: 'warn',
    hint: $localize`:@@case.rule.velocity:Too many payments or too much money in a short time`,
  },
  STRUCTURING: {
    label: $localize`:@@reason.structuring:Structuring`,
    icon: 'split',
    tone: 'warn',
    hint: $localize`:@@case.rule.structuring:Payments split just under a reporting limit`,
  },
  NEW_HIGH_RISK_COUNTRY: {
    label: $localize`:@@reason.country:High-risk country`,
    icon: 'flag',
    tone: 'warn',
    hint: $localize`:@@case.rule.country:First payment to a high-risk country`,
  },
  ANOMALY: {
    label: $localize`:@@reason.anomaly:Anomaly`,
    icon: 'activity',
    tone: 'violet',
    hint: $localize`:@@case.rule.anomaly:Unusual for this customer (anomaly model)`,
  },
  LIST_UPDATE_MATCH: {
    label: $localize`:@@reason.listUpdate:New list entry`,
    icon: 'filePlus',
    tone: 'danger',
    hint: $localize`:@@reason.listUpdate.hint:A new list version added a matching name`,
  },
  SCREENING_UNAVAILABLE: {
    label: $localize`:@@reason.unavailable:Check offline`,
    icon: 'cloudOff',
    tone: 'neutral',
    hint: $localize`:@@reason.unavailable.hint:The list search did not answer, so the payment was held to be safe`,
  },
};

export function reasonLook(reason: string): Look {
  return REASON[reason] ?? { label: reason, icon: 'flag', tone: 'neutral' };
}

/** The behaviour rules that can fire (US-18) map to the hold reason of the same name. */
export function ruleLook(rule: string): Look {
  return reasonLook(rule);
}

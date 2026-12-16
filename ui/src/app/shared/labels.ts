import { IconName } from './icon';

export type Tone = 'critical' | 'warning' | 'success' | 'info' | 'teal' | 'neutral';

export interface Look {
  readonly label: string;
  readonly icon: IconName;
  readonly tone: Tone;
  /** Longer wording, shown on hover and in detail panels. */
  readonly hint?: string;
}

/**
 * Risk at or above this needs a second person even to clear (same default as the server,
 * `rased.cases.high-risk-threshold`). The UI only uses it to colour and to warn; the server
 * decides.
 */
export const HIGH_RISK = 0.85;

/**
 * Display bands for the server's risk score (0 to 1). They only group scores for reading; the
 * server's own rules use the score itself. "High" starts at the four-eyes threshold, so every
 * High or Critical clear needs a supervisor.
 */
export const RISK_BANDS = { critical: 0.95, high: HIGH_RISK, medium: 0.6 } as const;

export type RiskLevel = 'critical' | 'high' | 'medium' | 'low';

export function riskLevel(score: string | number): RiskLevel {
  const s = Number(score);
  return s >= RISK_BANDS.critical
    ? 'critical'
    : s >= RISK_BANDS.high
      ? 'high'
      : s >= RISK_BANDS.medium
        ? 'medium'
        : 'low';
}

export const RISK_LOOK: Record<RiskLevel, { label: string; tone: Tone }> = {
  critical: { label: $localize`:@@risk.critical:Critical`, tone: 'critical' },
  high: { label: $localize`:@@risk.high:High`, tone: 'critical' },
  medium: { label: $localize`:@@risk.medium:Medium`, tone: 'warning' },
  low: { label: $localize`:@@risk.low:Low`, tone: 'neutral' },
};

/** Statuses an analyst or supervisor still has to act on. */
export const OPEN_STATUSES = ['OPEN', 'IN_REVIEW', 'PENDING_APPROVAL'] as const;

const STATUS: Record<string, Look> = {
  OPEN: {
    label: $localize`:@@status.open:Awaiting review`,
    icon: 'inbox',
    tone: 'warning',
  },
  IN_REVIEW: { label: $localize`:@@status.inReview:In review`, icon: 'eye', tone: 'info' },
  PENDING_APPROVAL: {
    label: $localize`:@@status.pending:Awaiting supervisor`,
    icon: 'users',
    tone: 'warning',
  },
  CLEARED: { label: $localize`:@@status.cleared:Cleared`, icon: 'check', tone: 'success' },
  ESCALATED: { label: $localize`:@@status.escalated:Escalated`, icon: 'arrowUp', tone: 'critical' },
  REPORT_DRAFTED: {
    label: $localize`:@@status.reported:Report drafted`,
    icon: 'filePlus',
    tone: 'critical',
  },
};

export function statusLook(status: string): Look {
  return STATUS[status] ?? { label: status, icon: 'clock', tone: 'neutral' };
}

export const ALL_STATUSES = Object.keys(STATUS);

const REASON: Record<string, Look> = {
  SANCTIONS_MATCH: {
    label: $localize`:@@reason.sanctions:Sanctions match`,
    icon: 'shieldAlert',
    tone: 'critical',
    hint: $localize`:@@reason.sanctions.hint:A name is close to an entry on a sanctions list`,
  },
  VELOCITY: {
    label: $localize`:@@reason.velocity:Unusual velocity`,
    icon: 'zap',
    tone: 'warning',
    hint: $localize`:@@case.rule.velocity:Too many payments or too much money in a short time`,
  },
  STRUCTURING: {
    label: $localize`:@@reason.structuring:Structuring`,
    icon: 'split',
    tone: 'warning',
    hint: $localize`:@@case.rule.structuring:Payments split just under a reporting limit`,
  },
  NEW_HIGH_RISK_COUNTRY: {
    label: $localize`:@@reason.country:High-risk geography`,
    icon: 'mapPin',
    tone: 'warning',
    hint: $localize`:@@case.rule.country:First payment to a high-risk country`,
  },
  ANOMALY: {
    label: $localize`:@@reason.anomaly:Anomaly`,
    icon: 'activity',
    tone: 'info',
    hint: $localize`:@@case.rule.anomaly:Unusual for this customer (anomaly model)`,
  },
  LIST_UPDATE_MATCH: {
    label: $localize`:@@reason.listUpdate:List update match`,
    icon: 'filePlus',
    tone: 'critical',
    hint: $localize`:@@reason.listUpdate.hint:A new list version added a matching name`,
  },
  SCREENING_UNAVAILABLE: {
    label: $localize`:@@reason.unavailable:Screening unavailable`,
    icon: 'cloudOff',
    tone: 'neutral',
    hint: $localize`:@@reason.unavailable.hint:The list search did not answer, so the payment was held to be safe`,
  },
};

export function reasonLook(reason: string): Look {
  return REASON[reason] ?? { label: reason, icon: 'flag', tone: 'neutral' };
}

export const ALL_REASONS = Object.keys(REASON);

/** The behaviour rules that can fire (US-18) map to the hold reason of the same name. */
export function ruleLook(rule: string): Look {
  return reasonLook(rule);
}

/** An amount the way the app's language writes it (48,500.00 or 48 500,00). */
export function money(amount: string): string {
  const n = Number(amount);
  if (Number.isNaN(n)) {
    return amount;
  }
  return new Intl.NumberFormat($localize.locale ?? 'en', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(n);
}

import { IconName } from './icon';

/** How a code from the API is shown: a short label, an icon and a colour tone. */
export interface Look {
  readonly label: string;
  readonly icon: IconName;
  readonly tone: Tone;
}

export type Tone = 'danger' | 'warn' | 'ok' | 'info' | 'violet' | 'neutral';

/**
 * Clearing a case at or above this risk needs a second person (four-eyes). Same default as the
 * backend's `rased.cases.high-risk-threshold`; the server decides, this only shows it.
 */
export const FOUR_EYES_AT = 0.85;

const REASONS: Record<string, Look> = {
  SANCTIONS_MATCH: {
    label: $localize`:@@reason.sanctions:Sanctions match`,
    icon: 'shield',
    tone: 'danger',
  },
  LIST_UPDATE_MATCH: {
    label: $localize`:@@reason.listUpdate:New list entry`,
    icon: 'refresh',
    tone: 'danger',
  },
  VELOCITY: { label: $localize`:@@reason.velocity:Too fast`, icon: 'zap', tone: 'warn' },
  STRUCTURING: {
    label: $localize`:@@reason.structuring:Split amounts`,
    icon: 'layers',
    tone: 'warn',
  },
  NEW_HIGH_RISK_COUNTRY: {
    label: $localize`:@@reason.country:Risky country`,
    icon: 'globe',
    tone: 'warn',
  },
  ANOMALY: { label: $localize`:@@reason.anomaly:Unusual`, icon: 'sparkle', tone: 'violet' },
  SCREENING_UNAVAILABLE: {
    label: $localize`:@@reason.unavailable:Check offline`,
    icon: 'offline',
    tone: 'neutral',
  },
};

const STATUSES: Record<string, Look> = {
  OPEN: { label: $localize`:@@status.open:New`, icon: 'inbox', tone: 'info' },
  IN_REVIEW: { label: $localize`:@@status.inReview:In review`, icon: 'clock', tone: 'info' },
  PENDING_APPROVAL: {
    label: $localize`:@@status.pending:Awaiting 2nd approval`,
    icon: 'users',
    tone: 'violet',
  },
  CLEARED: { label: $localize`:@@status.cleared:Cleared`, icon: 'check', tone: 'ok' },
  ESCALATED: { label: $localize`:@@status.escalated:Escalated`, icon: 'arrowUp', tone: 'danger' },
  REPORT_DRAFTED: { label: $localize`:@@status.reported:Reported`, icon: 'file', tone: 'danger' },
};

export function reasonLook(code: string): Look {
  return REASONS[code] ?? { label: code, icon: 'alert', tone: 'neutral' };
}

export function statusLook(code: string): Look {
  return STATUSES[code] ?? { label: code, icon: 'clock', tone: 'neutral' };
}

/** Risk band of a score between 0 and 1, for colour only. */
export function riskLevel(score: string | number): 'high' | 'medium' | 'low' {
  const s = Number(score);
  return s >= FOUR_EYES_AT ? 'high' : s >= 0.6 ? 'medium' : 'low';
}

/** A score between 0 and 1 as a CSS width, clamped. */
export function percent(score: string | number): string {
  const s = Math.max(0, Math.min(1, Number(score) || 0));
  return `${(s * 100).toFixed(1)}%`;
}

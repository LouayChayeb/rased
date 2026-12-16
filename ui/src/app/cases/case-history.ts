import { CaseDetail } from '../alerts/cases-api';
import { money, statusLook } from '../shared/labels';
import { TimelineItem } from '../shared/ui';

const ACTION_LABEL = {
  CLEAR: $localize`:@@history.cleared:cleared`,
  ESCALATE: $localize`:@@history.escalated:escalated`,
};

/**
 * Everything that happened to a case, oldest first, from what the case API returns: payment
 * received, screened, case opened, each analyst action, each supervisor decision, and the steps
 * still to come.
 */
export function caseHistory(c: CaseDetail): TimelineItem[] {
  const items: TimelineItem[] = [];
  if (c.payment) {
    items.push({
      at: c.payment.receivedAt,
      icon: 'send',
      title: $localize`:@@history.received:Payment received`,
      detail: `${money(c.payment.amount)} ${c.payment.currency} · ${c.payment.channel}`,
    });
  }
  if (c.decision) {
    items.push({
      at: c.decision.decidedAt,
      icon: 'shield',
      title: $localize`:@@history.screened:Screening completed: held`,
      detail: c.decision.listVersions.join(', '),
      tone: 'warning',
    });
  }
  items.push({
    at: c.openedAt,
    icon: 'folder',
    title: c.listMatch
      ? $localize`:@@history.openedByList:Case opened by a list update`
      : $localize`:@@history.opened:Alert raised, case opened`,
    tone: 'warning',
  });
  const events: (TimelineItem & { sort: string })[] = [];
  for (const a of c.actions) {
    events.push({
      sort: a.at,
      at: a.at,
      icon: a.action === 'CLEAR' ? 'check' : 'arrowUp',
      title: `${a.actor} ${ACTION_LABEL[a.action] ?? a.action}`,
      detail: a.comment,
      tone: a.action === 'CLEAR' ? 'success' : 'critical',
    });
  }
  for (const ap of c.approvals) {
    if (ap.checker && ap.decidedAt) {
      events.push({
        sort: ap.decidedAt,
        at: ap.decidedAt,
        icon: ap.result === 'APPROVE' ? 'check' : 'x',
        title:
          ap.result === 'APPROVE'
            ? $localize`:@@history.approved:${ap.checker}:checker: approved (second person)`
            : $localize`:@@history.rejected:${ap.checker}:checker: rejected (second person)`,
        detail: ap.comment ?? undefined,
        tone: ap.result === 'APPROVE' ? 'success' : 'critical',
      });
    }
  }
  events.sort((a, b) => a.sort.localeCompare(b.sort));
  items.push(
    ...events.map((e) => ({
      at: e.at,
      icon: e.icon,
      title: e.title,
      detail: e.detail,
      tone: e.tone,
    })),
  );
  const waiting = c.approvals.find((a) => !a.checker);
  if (waiting) {
    items.push({
      at: null,
      icon: 'users',
      title: $localize`:@@history.waiting:Waiting for a supervisor`,
      detail: `${ACTION_LABEL[waiting.proposed]} · ${waiting.maker}`,
      tone: 'warning',
      pending: true,
    });
  } else if (['OPEN', 'IN_REVIEW'].includes(c.status)) {
    items.push({
      at: null,
      icon: 'user',
      title: $localize`:@@history.awaitingAnalyst:Waiting for an analyst decision`,
      pending: true,
    });
  } else {
    items.push({
      at: null,
      icon: statusLook(c.status).icon,
      title: statusLook(c.status).label,
      tone: c.status === 'CLEARED' ? 'success' : 'critical',
    });
  }
  return items;
}

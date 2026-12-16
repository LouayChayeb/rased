import { timeAgo } from './ago';
import { reasonLook, riskLevel, statusLook } from './labels';

describe('shared labels', () => {
  it('colours risk the way the server decides four-eyes (0.85 and up is high)', () => {
    expect(riskLevel('0.85')).toBe('high');
    expect(riskLevel('0.8499')).toBe('medium');
    expect(riskLevel('0.60')).toBe('medium');
    expect(riskLevel('0.5')).toBe('low');
  });

  it('turns server codes into short labels, and keeps unknown codes readable', () => {
    expect(statusLook('PENDING_APPROVAL').tone).toBe('warning');
    expect(reasonLook('SANCTIONS_MATCH').label).toBe('Sanctions match');
    expect(reasonLook('SOMETHING_NEW').label).toBe('SOMETHING_NEW');
  });

  it('says how long ago, in the app language', () => {
    const now = Date.parse('2026-12-15T10:00:00Z');
    expect(timeAgo('2026-12-15T09:55:00Z', 'en', now)).toBe('5 min. ago');
    expect(timeAgo('2026-12-14T10:00:00Z', 'en', now)).toBe('yesterday');
    expect(timeAgo('2026-12-15T09:55:00Z', 'fr', now)).toMatch(/^il y a 5\s*min/);
  });
});

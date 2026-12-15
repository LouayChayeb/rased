import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuditRow } from '../console/console-api';
import { AuditTrail } from './audit-trail';

function row(seq: number, ok = true): AuditRow {
  return {
    seq,
    eventType: 'DECISION_MADE',
    actor: 'system',
    at: '2026-12-14T10:00:00Z',
    listVersion: 'OFAC_SDN#3',
    ruleVersion: 'rules-v1',
    modelVersion: 'iforest-1',
    payload: { decisionId: 'd-' + seq },
    prevHash: 'p'.repeat(64),
    hash: 'h'.repeat(64),
    hashMatches: ok,
    linked: true,
  };
}

describe('AuditTrail', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AuditTrail],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  async function render() {
    const fixture = TestBed.createComponent(AuditTrail);
    fixture.detectChanges();
    TestBed.tick();
    http.expectOne('/api/v1/audit/event-types').flush(['DECISION_MADE', 'CASE_CLOSED']);
    http
      .expectOne((r) => r.url === '/api/v1/audit/entries')
      .flush({ items: [row(3), row(2, false)], total: 3, nextBefore: 2 });
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, view: fixture.nativeElement as HTMLElement };
  }

  it('marks each entry verified or changed', async () => {
    const { view } = await render();
    const rows = Array.from(view.querySelectorAll('tr.entry'));

    expect(rows).toHaveLength(2);
    expect(rows[0].querySelector('.badge')?.getAttribute('data-tone')).toBe('success');
    expect(rows[1].querySelector('.badge')?.getAttribute('data-tone')).toBe('critical');
  });

  it('loads older entries before the last one shown', async () => {
    const { view, fixture } = await render();
    Array.from(view.querySelectorAll<HTMLButtonElement>('.more button'))[0].click();

    const req = http.expectOne((r) => r.url === '/api/v1/audit/entries');
    expect(req.request.params.get('before')).toBe('2');
    req.flush({ items: [row(1)], total: 3, nextBefore: null });
    fixture.detectChanges();

    expect(view.querySelectorAll('tr.entry')).toHaveLength(3);
    expect(view.querySelector('.more button')).toBeNull();
  });

  it('checks the whole chain and reports a break', async () => {
    const { view, fixture } = await render();
    view.querySelector<HTMLButtonElement>('button.verify')!.click();
    http.expectOne({ method: 'POST', url: '/api/v1/audit/verify' }).flush({
      valid: false,
      checked: 17,
      firstBrokenSeq: 18,
      problem: 'CONTENT_CHANGED',
      lastHash: null,
    });
    fixture.detectChanges();

    expect(view.querySelector('[role="alert"]')?.textContent).toContain('Broken at entry 18');
  });
});

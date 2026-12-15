import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CaseDetail } from '../alerts/cases-api';
import { CaseDetailPage } from './case-detail';

describe('CaseDetailPage', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CaseDetailPage],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  const detail: CaseDetail = {
    caseId: 'c1aa0000-0000-0000-0000-000000000000',
    paymentId: 'p1',
    decisionId: 'd1',
    listMatch: null,
    status: 'OPEN',
    riskScore: '0.9100',
    holdReasons: ['SANCTIONS_MATCH'],
    openedAt: '2026-12-14T10:00:00Z',
    payment: {
      endToEndId: 'E2E-1',
      amount: '1500.5',
      currency: 'TND',
      channel: 'TRANSFER',
      remittanceInfo: null,
      receivedAt: '2026-12-14T09:59:00Z',
      debtor: {
        name: 'محمد بن علي',
        nameLatin: 'Mhmd Bn Aly',
        accountMasked: 'TN59 •••• 1234',
        account: 'TN5910005355001234561234',
        country: 'TN',
        birthYear: 1971,
        nationality: null,
      },
      creditor: {
        name: 'Acme Trading SARL',
        nameLatin: 'Acme Trading SARL',
        accountMasked: 'FR76 •••• 5678',
        account: null,
        country: 'FR',
        birthYear: null,
        nationality: null,
      },
    },
    decision: {
      outcome: 'HOLD',
      decidedAt: '2026-12-14T10:00:00Z',
      listVersions: ['OFAC_SDN#1'],
      ruleVersion: 'thresholds-v2',
      modelVersion: 'none',
      monitoringVersion: 'rules-v1',
    },
    evidence: [
      {
        party: 'DEBTOR',
        listVersion: 'OFAC_SDN#1',
        entryRef: 'SDN-1001',
        matchedName: 'BIN aly mhmd',
        matchedTokens: ['aly', 'mhmd'],
        matcherScores: { JARO_WINKLER: '0.95', TOKEN_SET: '1' },
        nameScore: '0.96',
        adjustments: [{ kind: 'NATIONALITY_DIFFERS', delta: '-0.05', detail: 'TN and SY' }],
        finalScore: '0.91',
        hit: true,
      },
    ],
    ruleHits: [],
    actions: [
      {
        actionId: 'a1',
        action: 'ESCALATE',
        actor: 'analyst1',
        comment: 'Same birth year',
        risky: true,
        at: '2026-12-14T10:05:00Z',
      },
    ],
    approvals: [
      {
        approvalId: 'ap1',
        proposed: 'ESCALATE',
        maker: 'analyst1',
        requestedAt: '2026-12-14T10:05:00Z',
        checker: null,
        result: null,
        comment: null,
        decidedAt: null,
      },
    ],
  };

  async function render(answer: CaseDetail | 'error'): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(CaseDetailPage);
    fixture.componentRef.setInput('caseId', detail.caseId);
    fixture.detectChanges();
    const req = http.expectOne(`/api/v1/cases/${detail.caseId}`);
    if (answer === 'error') {
      req.flush('nope', { status: 404, statusText: 'Not Found' });
    } else {
      req.flush(answer);
    }
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows an Arabic name right to left, next to its Latin form (AC-US-16.1)', async () => {
    const view = await render(detail);
    const debtor = view.querySelector('[data-party="DEBTOR"]');
    const name = debtor?.querySelector('.name bdi');

    expect(name?.textContent?.trim()).toBe('محمد بن علي');
    expect(name?.getAttribute('dir')).toBe('auto');
    expect(name?.getAttribute('lang')).toBe('ar');
    expect(debtor?.querySelector('.latin')?.textContent?.trim()).toBe('Mhmd Bn Aly');
  });

  it('explains which behaviour rule held the payment (US-18)', async () => {
    const view = await render({
      ...detail,
      holdReasons: ['STRUCTURING'],
      ruleHits: [
        {
          rule: 'STRUCTURING',
          detail: '5 payments between 4,500 and 5,000 TND within 60 minutes',
        },
      ],
    });
    const item = view.querySelector('.rule-hits li');

    expect(item?.querySelector('strong')?.textContent).toBe(
      'Payments split just under a reporting limit',
    );
    expect(item?.querySelector('span[lang="en"]')?.textContent).toContain('5 payments');
  });

  it('shows no rules section when no rule fired', async () => {
    const view = await render(detail);

    expect(view.querySelector('.rule-hits')).toBeNull();
  });

  it('does not repeat a Latin name, and marks it as not Arabic', async () => {
    const view = await render(detail);
    const creditor = view.querySelector('[data-party="CREDITOR"]');

    expect(creditor?.querySelector('.name bdi')?.hasAttribute('lang')).toBe(false);
    expect(creditor?.querySelector('.latin')?.textContent?.trim()).toBe('same');
  });

  it('shows the full account here, or the masked one for older payments (FR-CAS-07)', async () => {
    const view = await render(detail);

    expect(view.querySelector('[data-party="DEBTOR"] .account')?.textContent?.trim()).toBe(
      'TN5910005355001234561234',
    );
    expect(view.querySelector('[data-party="CREDITOR"] .account')?.textContent?.trim()).toBe(
      'FR76 •••• 5678',
    );
  });

  it('shows the evidence, the versions and the history', async () => {
    const view = await render(detail);

    expect(view.querySelector('.hit')?.textContent).toContain('SDN-1001');
    expect(view.querySelector('.hit')?.textContent).toContain('NATIONALITY_DIFFERS');
    expect(view.querySelector('.versions')?.textContent).toContain('OFAC_SDN#1');
    expect(view.querySelector('.history')?.textContent).toContain('analyst1');
    expect(view.querySelector('.history .pending')).not.toBeNull();
  });

  it('explains a case found by a list update (US-03)', async () => {
    const view = await render({
      ...detail,
      decisionId: null,
      holdReasons: ['LIST_UPDATE_MATCH'],
      listMatch: { listVersion: 'UN_CONSOLIDATED#119', entryRef: 'QDe.999', party: 'CREDITOR' },
    });
    const text = view.querySelector('.list-match')?.textContent ?? '';

    expect(text).toContain('payee');
    expect(text).toContain('UN_CONSOLIDATED#119');
    expect(text).toContain('QDe.999');
  });

  it('shows no list-update note for a normal held payment', async () => {
    const view = await render(detail);
    expect(view.querySelector('.list-match')).toBeNull();
  });

  it('shows where the case is: waiting for the second person', async () => {
    const view = await render({ ...detail, status: 'PENDING_APPROVAL' });
    const states = Array.from(view.querySelectorAll('.journey li')).map((li) =>
      li.getAttribute('data-state'),
    );

    expect(states).toEqual(['done', 'done', 'done', 'done', 'current', 'upcoming']);
  });

  it('marks the second person as skipped when a low-risk clear closed the case', async () => {
    const view = await render({ ...detail, status: 'CLEARED', approvals: [] });
    const last = Array.from(view.querySelectorAll('.journey li')).slice(-2);

    expect(last.map((li) => li.getAttribute('data-state'))).toEqual(['skipped', 'done']);
    expect(last[1].textContent).toContain('Cleared');
  });

  it('says so when the case cannot be loaded', async () => {
    const view = await render('error');
    expect(view.querySelector('[role="alert"]')?.textContent).toContain('could not be loaded');
  });
});

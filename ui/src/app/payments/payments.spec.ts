import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PaymentPage } from '../console/console-api';
import { Payments } from './payments';

const page: PaymentPage = {
  page: 0,
  size: 50,
  total: 1,
  items: [
    {
      paymentId: '7d0c0a63-0000-4000-8000-000000000001',
      decisionId: 'd-1',
      endToEndId: 'E2E-1',
      receivedAt: '2026-12-14T10:00:00Z',
      amount: '1200',
      currency: 'EUR',
      channel: 'SEPA',
      debtor: { name: 'Acme', accountMasked: 'TN59 •••• 1234', country: 'TN' },
      creditor: { name: 'Globex', accountMasked: 'FR76 •••• 9876', country: 'FR' },
      outcome: 'HOLD',
      riskScore: '0.91',
      holdReasons: ['SANCTIONS_MATCH'],
      decidedAt: '2026-12-14T10:00:01Z',
    },
  ],
};

describe('Payments', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Payments],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  async function render() {
    const fixture = TestBed.createComponent(Payments);
    fixture.detectChanges();
    TestBed.tick();
    http.expectOne((r) => r.url === '/api/v1/payments').flush(page);
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, view: fixture.nativeElement as HTMLElement };
  }

  it('lists screened payments with parties, amount and outcome', async () => {
    const { view } = await render();
    const row = view.querySelector('tbody tr')!;

    expect(row.textContent).toContain('E2E-1');
    expect(row.textContent).toContain('Acme');
    expect(row.textContent).toContain('Globex');
    expect(row.textContent).toContain('EUR');
    expect(row.textContent).toContain('Held');
  });

  it('asks the server again when the outcome filter changes', async () => {
    const { view, fixture } = await render();
    view.querySelector<HTMLButtonElement>('button[data-outcome="HOLD"]')!.click();
    fixture.detectChanges();
    TestBed.tick();

    const req = http.expectOne((r) => r.url === '/api/v1/payments');
    expect(req.request.params.get('outcome')).toBe('HOLD');
    expect(req.request.params.get('page')).toBe('0');
    req.flush({ ...page, items: [], total: 0 });
  });

  it('opens the details with a link to the Entity Explorer', async () => {
    const { view, fixture } = await render();
    view.querySelector<HTMLElement>('tbody tr')!.click();
    fixture.detectChanges();

    const links = Array.from(view.querySelectorAll<HTMLAnchorElement>('.detail a'));
    expect(links.some((a) => a.getAttribute('href')?.includes('/entities'))).toBe(true);
  });
});

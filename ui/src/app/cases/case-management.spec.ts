import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { QueuePage } from '../alerts/cases-api';
import { CaseManagement } from './case-management';

describe('CaseManagement', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CaseManagement],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  const page: QueuePage = {
    items: [
      {
        caseId: 'c1',
        paymentId: 'p1',
        status: 'OPEN',
        riskScore: '0.9000',
        holdReasons: ['SANCTIONS_MATCH'],
        openedAt: '2026-12-14T10:00:00Z',
      },
    ],
    page: 0,
    size: 50,
    total: 1,
  };

  async function start() {
    const fixture = TestBed.createComponent(CaseManagement);
    fixture.detectChanges();
    const req = http.expectOne((r) => r.url === '/api/v1/cases');
    req.flush(page);
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, req, view: fixture.nativeElement as HTMLElement };
  }

  it('asks the server for every unfinished state on the first tab', async () => {
    const { req, view } = await start();

    expect(req.request.params.getAll('status')).toEqual(['OPEN', 'IN_REVIEW', 'PENDING_APPROVAL']);
    expect(view.querySelectorAll('tbody tr').length).toBe(1);
  });

  it('asks again with the tab’s own states when the tab changes', async () => {
    const { fixture, view } = await start();
    const cleared = Array.from(view.querySelectorAll<HTMLButtonElement>('[role=tab]')).at(-1)!;
    cleared.click();
    fixture.detectChanges();

    const req = http.expectOne((r) => r.url === '/api/v1/cases');
    expect(req.request.params.getAll('status')).toEqual(['CLEARED']);
    expect(cleared.getAttribute('aria-selected')).toBe('true');
  });

  it('loads the details of the case clicked', async () => {
    const { fixture, view } = await start();
    view.querySelector<HTMLElement>('tbody tr')!.click();
    fixture.detectChanges();

    http.expectOne('/api/v1/cases/c1');
  });
});

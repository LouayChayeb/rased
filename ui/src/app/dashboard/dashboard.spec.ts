import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Dashboard as DashboardData } from '../console/console-api';
import { Dashboard } from './dashboard';

const data: DashboardData = {
  from: '2026-12-14T10:00:00Z',
  to: '2026-12-15T10:00:00Z',
  screened: { total: 40, passed: 30, held: 10 },
  holdReasons: { SANCTIONS_MATCH: 6, ANOMALY: 4 },
  hourly: Array.from({ length: 24 }, (_, i) => ({
    start: new Date(Date.UTC(2026, 11, 14, 10 + i)).toISOString(),
    passed: i === 3 ? 30 : 0,
    held: i === 3 ? 10 : 0,
  })),
  riskHistogram: [10, 8, 6, 4, 2, 2, 2, 2, 2, 2],
  cases: { OPEN: 3, IN_REVIEW: 2, PENDING_APPROVAL: 1, CLOSED_CLEARED: 4, CLOSED_ESCALATED: 0 },
  approvalsWaiting: 1,
  listVersions: ['OFAC_SDN#3', 'UN_CONSOLIDATED#119'],
};

describe('Dashboard', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Dashboard],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  async function render() {
    const fixture = TestBed.createComponent(Dashboard);
    fixture.detectChanges();
    TestBed.tick();
    const req = http.expectOne((r) => r.url === '/api/v1/dashboard');
    expect(req.request.params.get('hours')).toBe('24');
    req.flush(data);
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, view: fixture.nativeElement as HTMLElement };
  }

  it('shows the counts the server sent', async () => {
    const { view } = await render();
    const kpis = Array.from(view.querySelectorAll('.kpi')).map((k) => k.textContent ?? '');

    expect(kpis[0]).toContain('40');
    expect(kpis[1]).toContain('10');
    expect(kpis[1]).toContain('25%');
    expect(kpis[2]).toContain('5');
    expect(kpis[3]).toContain('1');
    expect(view.textContent).toContain('OFAC_SDN#3');
  });

  it('asks for a longer window when one is picked', async () => {
    const { view, fixture } = await render();
    const week = Array.from(view.querySelectorAll<HTMLButtonElement>('.segmented button'))[1];
    week.click();
    fixture.detectChanges();
    TestBed.tick();

    const req = http.expectOne((r) => r.url === '/api/v1/dashboard');
    expect(req.request.params.get('hours')).toBe('168');
    req.flush(data);
  });
});

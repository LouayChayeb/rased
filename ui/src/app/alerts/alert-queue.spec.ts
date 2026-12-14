import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AlertQueue } from './alert-queue';
import { QueuePage } from './cases-api';

describe('AlertQueue', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AlertQueue],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  const page: QueuePage = {
    items: [
      {
        caseId: 'c1',
        paymentId: 'p1',
        status: 'OPEN',
        riskScore: '0.9900',
        holdReasons: ['SANCTIONS_MATCH'],
        openedAt: '2026-12-14T10:00:00Z',
      },
      {
        caseId: 'c2',
        paymentId: 'p2',
        status: 'OPEN',
        riskScore: '0.7000',
        holdReasons: ['SCREENING_UNAVAILABLE'],
        openedAt: '2026-12-14T11:00:00Z',
      },
    ],
    page: 0,
    size: 50,
    total: 2,
  };

  async function render(answer: QueuePage | 'error'): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(AlertQueue);
    fixture.detectChanges();
    const req = http.expectOne((r) => r.url === '/api/v1/cases');
    expect(req.request.params.get('size')).toBe('50');
    if (answer === 'error') {
      req.flush('down', { status: 503, statusText: 'Unavailable' });
    } else {
      req.flush(answer);
    }
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('lists alerts in the order the server sends (highest risk first)', async () => {
    const view = await render(page);
    const rows = Array.from(view.querySelectorAll('tbody tr'));

    expect(rows.map((r) => r.querySelector('.risk')?.textContent?.trim())).toEqual([
      '0.9900',
      '0.7000',
    ]);
    expect(rows[0].querySelector('.risk')?.getAttribute('data-level')).toBe('high');
    expect(view.textContent).toContain('2 open alerts');
  });

  it('moves the selection with j and k', async () => {
    const view = await render(page);
    const selected = () =>
      Array.from(view.querySelectorAll('tbody tr')).findIndex((r) =>
        r.classList.contains('selected'),
      );
    expect(selected()).toBe(0);

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'j' }));
    TestBed.tick();
    expect(selected()).toBe(1);

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'j' }));
    TestBed.tick();
    expect(selected()).toBe(1); // stays on the last one

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k' }));
    TestBed.tick();
    expect(selected()).toBe(0);
  });

  it('says so when there is nothing to review', async () => {
    const view = await render({ items: [], page: 0, size: 50, total: 0 });

    expect(view.textContent).toContain('No open alerts');
  });

  it('shows an error instead of an empty queue when the API fails', async () => {
    const view = await render('error');

    expect(view.querySelector('[role=alert]')?.textContent).toContain('could not be loaded');
  });
});

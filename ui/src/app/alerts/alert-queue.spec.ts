import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AlertQueue } from './alert-queue';
import { QueuePage } from './cases-api';

describe('AlertQueue', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AlertQueue],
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
      '0.99',
      '0.70',
    ]);
    expect(rows[0].querySelector('.risk')?.getAttribute('data-level')).toBe('critical');
    expect(view.textContent).toContain('2 active alerts');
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

  it('needs a comment, then clears the selected alert and reloads the queue', async () => {
    const fixture = TestBed.createComponent(AlertQueue);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/cases').flush(page);
    await fixture.whenStable();
    fixture.detectChanges();
    const view = fixture.nativeElement as HTMLElement;
    const clear = view.querySelector<HTMLButtonElement>('button.clear')!;

    clear.click();
    fixture.detectChanges();
    expect(view.querySelector('[role=alert]')?.textContent).toContain('Write why');
    http.expectNone((r) => r.method === 'POST');

    const box = view.querySelector('textarea')!;
    box.value = 'Different birth year.';
    box.dispatchEvent(new Event('input'));
    clear.click();
    const post = http.expectOne('/api/v1/cases/c1/actions');
    expect(post.request.body).toEqual({ action: 'CLEAR', comment: 'Different birth year.' });
    post.flush({ caseId: 'c1', status: 'CLEARED', approvalId: null });
    TestBed.tick(); // the queue reloads
    http
      .expectOne((r) => r.url === '/api/v1/cases')
      .flush({ ...page, items: [page.items[1]], total: 1 });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(view.querySelector('[role=status]')?.textContent).toContain('Cleared');
    expect(view.querySelectorAll('tbody tr').length).toBe(1);
  });

  it('says when an escalation waits for a supervisor, and shows server problems', async () => {
    const fixture = TestBed.createComponent(AlertQueue);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/cases').flush(page);
    await fixture.whenStable();
    fixture.detectChanges();
    const view = fixture.nativeElement as HTMLElement;
    const box = view.querySelector('textarea')!;
    box.value = 'Same birth year.';
    box.dispatchEvent(new Event('input'));

    view.querySelector<HTMLButtonElement>('button.escalate')!.click();
    http
      .expectOne('/api/v1/cases/c1/actions')
      .flush({ caseId: 'c1', status: 'PENDING_APPROVAL', approvalId: 'a1' });
    TestBed.tick();
    http.expectOne((r) => r.url === '/api/v1/cases').flush(page);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(view.querySelector('[role=status]')?.textContent).toContain('supervisor');

    box.value = 'Again.';
    box.dispatchEvent(new Event('input'));
    view.querySelector<HTMLButtonElement>('button.clear')!.click();
    http
      .expectOne('/api/v1/cases/c1/actions')
      .flush(
        { detail: 'The case is not in a state that allows this.' },
        { status: 409, statusText: 'Conflict' },
      );
    fixture.detectChanges();
    expect(view.querySelector('[role=alert]')?.textContent).toContain('not in a state');
  });
});

import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ListVersionSummary } from './admin-api';
import { ListVersions } from './list-versions';

describe('ListVersions', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ListVersions],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  const versions: ListVersionSummary[] = [
    {
      versionId: 'UN_CONSOLIDATED#119',
      source: 'UN_CONSOLIDATED',
      sequence: 119,
      downloadedAt: '2026-12-14T03:00:00Z',
      checksumSha256: 'a'.repeat(64),
      sourceUrl: 'https://scsanctions.un.org/resources/xml/en/consolidated.xml',
      entryCount: 1004,
      added: 3,
      removed: 1,
      current: true,
    },
    {
      versionId: 'UN_CONSOLIDATED#118',
      source: 'UN_CONSOLIDATED',
      sequence: 118,
      downloadedAt: '2026-12-13T03:00:00Z',
      checksumSha256: 'b'.repeat(64),
      sourceUrl: 'https://scsanctions.un.org/resources/xml/en/consolidated.xml',
      entryCount: 1002,
      added: 0,
      removed: 0,
      current: false,
    },
  ];

  async function render(
    answer: ListVersionSummary[] | { status: number },
  ): Promise<{ view: HTMLElement; fixture: ReturnType<typeof TestBed.createComponent> }> {
    const fixture = TestBed.createComponent(ListVersions);
    fixture.detectChanges();
    const req = http.expectOne('/api/v1/lists/versions');
    if (Array.isArray(answer)) {
      req.flush(answer);
    } else {
      req.flush({ title: 'Forbidden' }, { status: answer.status, statusText: 'Forbidden' });
    }
    await fixture.whenStable();
    fixture.detectChanges();
    return { view: fixture.nativeElement as HTMLElement, fixture };
  }

  it('shows each version with date, checksum, entries and changes (AC-US-04.1)', async () => {
    const { view } = await render(versions);
    const rows = Array.from(view.querySelectorAll('.version'));

    expect(rows).toHaveLength(2);
    expect(rows[0].classList).toContain('current');
    expect(rows[0].textContent).toContain('UN_CONSOLIDATED#119');
    expect(rows[0].textContent).toContain('in use');
    expect(rows[0].textContent).toContain('1004');
    expect(rows[0].textContent).toContain('+3');
    expect(rows[0].textContent).toContain('−1');
    expect(rows[0].querySelector('code')?.getAttribute('title')).toBe('a'.repeat(64));
  });

  it('tells a non-admin the page is for administrators (AC-US-04.2)', async () => {
    const { view } = await render({ status: 403 });

    expect(view.querySelector('[role="alert"]')?.textContent).toContain('Only administrators');
    expect(view.querySelector('button')).toBeNull();
  });

  it('opens the entries of a version and searches them', async () => {
    const { view, fixture } = await render(versions);
    view.querySelector<HTMLButtonElement>('button.browse')?.click();
    fixture.detectChanges();
    TestBed.tick();
    http
      .expectOne((r) => r.url === '/api/v1/lists/versions/UN_CONSOLIDATED%23119/entries')
      .flush({
        items: [
          {
            sourceRef: 'QDi.001',
            entityType: 'INDIVIDUAL',
            primaryName: 'Ali Ben Salah',
            aliases: ['A. Salah'],
            birthYear: 1971,
            nationalities: ['TN'],
          },
        ],
        page: 0,
        size: 50,
        total: 1,
      });
    await fixture.whenStable();
    fixture.detectChanges();

    const row = view.querySelector('.entry');
    expect(row?.textContent).toContain('Ali Ben Salah');
    expect(row?.textContent).toContain('A. Salah');
    expect(row?.textContent).toContain('1971');

    const input = view.querySelector<HTMLInputElement>('.entries input')!;
    input.value = 'salah';
    input.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    TestBed.tick();
    const req = http.expectOne((r) => r.url.endsWith('/entries'));
    expect(req.request.params.get('q')).toBe('salah');
    expect(req.request.params.get('page')).toBe('0');
    req.flush({ items: [], page: 0, size: 50, total: 0 });
  });

  it('starts a list download and looks for the new version', async () => {
    const { view, fixture } = await render(versions);
    vi.useFakeTimers();
    view.querySelector<HTMLButtonElement>('button.download')?.click();
    http.expectOne({ method: 'POST', url: '/api/v1/lists/refresh' }).flush({ status: 'STARTED' });
    fixture.detectChanges();
    expect(view.querySelector<HTMLButtonElement>('button.download')?.disabled).toBe(true);

    vi.advanceTimersByTime(5000);
    TestBed.tick();
    http.expectOne('/api/v1/lists/versions').flush(versions);
    vi.useRealTimers();
  });
});

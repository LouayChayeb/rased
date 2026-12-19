import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CurrentUser } from '../auth/current-user';
import { answerParts, AssistantAnswer } from './assistant-api';
import { AssistantPanel } from './assistant-panel';

describe('AssistantPanel', () => {
  let http: HttpTestingController;
  let roles: string[];

  const answer = (over: Partial<AssistantAnswer> = {}): AssistantAnswer => ({
    answer: 'The payee scored 0.9100 against SDN-2001 [3]. Policy holds at 0.66 [5].',
    citations: [
      { id: 3, kind: 'EVIDENCE', ref: 'case/c1#evidence/0', version: null },
      { id: 5, kind: 'POLICY', ref: 'corpus/screening-policy.md#4.2', version: '8c78a33e7a89' },
    ],
    dontKnow: false,
    injectionFlagged: false,
    modelVersion: 'ollama:llama3.2:3b@a80c4f17acd5',
    interactionId: 'i1',
    ...over,
  });

  async function render(status = 'IN_REVIEW') {
    await TestBed.configureTestingModule({
      imports: [AssistantPanel],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: CurrentUser, useValue: { hasRole: (r: string) => roles.includes(r) } },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AssistantPanel);
    fixture.componentRef.setInput('caseId', 'c1');
    fixture.componentRef.setInput('status', status);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => (roles = ['analyst']));
  afterEach(() => http.verify());

  it('asks a suggested question and shows the answer with clickable sources', async () => {
    const fixture = await render();
    const el = fixture.nativeElement as HTMLElement;

    (el.querySelector('.chip') as HTMLButtonElement).click();
    const req = http.expectOne('/api/v1/cases/c1/assistant/explain');
    expect(req.request.body).toEqual({ question: 'Why was this held?' });
    req.flush(answer());
    fixture.detectChanges();

    expect(el.querySelector('[data-testid="assistant-answer"]')?.textContent).toContain(
      'The payee scored 0.9100 against SDN-2001',
    );
    expect(el.querySelectorAll('.cite').length).toBe(2);
    expect(el.querySelector('.sources')?.textContent).toContain('screening-policy · 4.2');
    expect(el.textContent).toContain('ollama:llama3.2:3b');

    (el.querySelectorAll('.cite')[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el.querySelector('.sources li.on')?.textContent).toContain('screening-policy');
  });

  /** AC-US-20.5: model output is text, never HTML. */
  it('shows markup from the model as plain text', async () => {
    const fixture = await render();
    const el = fixture.nativeElement as HTMLElement;

    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http
      .expectOne('/api/v1/cases/c1/assistant/explain')
      .flush(answer({ answer: '<img src=x onerror="alert(1)"><b>bold</b> held [3].' }));
    fixture.detectChanges();

    const text = el.querySelector('[data-testid="assistant-answer"]') as HTMLElement;
    expect(text.querySelector('img')).toBeNull();
    expect(text.querySelector('b')).toBeNull();
    expect(text.textContent).toContain('<img src=x onerror="alert(1)"><b>bold</b> held');
  });

  it('shows "I don\'t know" without sources, and the injection warning', async () => {
    const fixture = await render();
    const el = fixture.nativeElement as HTMLElement;

    (el.querySelector('.chip') as HTMLButtonElement).click();
    http.expectOne('/api/v1/cases/c1/assistant/explain').flush(
      answer({
        answer: "I don't know based on the available sources.",
        citations: [],
        dontKnow: true,
        injectionFlagged: true,
      }),
    );
    fixture.detectChanges();

    expect(el.querySelector('.unknown')?.textContent).toContain("I don't know");
    expect(el.querySelector('.sources')).toBeNull();
    expect(el.querySelector('.notice.warn')).not.toBeNull();
  });

  it('shows the server explanation when the model is down', async () => {
    const fixture = await render();
    const el = fixture.nativeElement as HTMLElement;

    (el.querySelector('.chip') as HTMLButtonElement).click();
    http
      .expectOne('/api/v1/cases/c1/assistant/explain')
      .flush({ detail: 'The language model is not answering.' }, { status: 503, statusText: 'x' });
    fixture.detectChanges();

    expect(el.querySelector('.notice.error')?.textContent).toContain('not answering');
  });

  it('offers a report only to an analyst on an escalated case, and saves the edited text', async () => {
    const fixture = await render('ESCALATED');
    const el = fixture.nativeElement as HTMLElement;
    let changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);

    (el.querySelector('.report button') as HTMLButtonElement).click();
    http
      .expectOne('/api/v1/cases/c1/assistant/draft-report')
      .flush(answer({ answer: '## Summary\nHeld [3].' }));
    fixture.detectChanges();
    await fixture.whenStable();
    const area = el.querySelector('textarea') as HTMLTextAreaElement;
    expect(area.value).toBe('## Summary\nHeld [3].');

    area.value = '## Summary\nEdited.';
    area.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (el.querySelector('.report-foot .btn-primary') as HTMLButtonElement).click();
    const put = http.expectOne('/api/v1/cases/c1/report-draft');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ text: '## Summary\nEdited.' });
    put.flush({
      caseId: 'c1',
      status: 'REPORT_DRAFTED',
      text: '## Summary\nEdited.',
      updatedBy: 'analyst1',
      updatedAt: '2026-12-19T09:00:00Z',
    });
    fixture.detectChanges();
    expect(changed).toBe(1);
  });

  it('has no report for an open case or for a supervisor', async () => {
    const fixture = await render('IN_REVIEW');
    expect((fixture.nativeElement as HTMLElement).querySelector('.report')).toBeNull();
  });

  it('has no report for a supervisor on an escalated case', async () => {
    roles = ['supervisor'];
    const fixture = await render('ESCALATED');
    expect((fixture.nativeElement as HTMLElement).querySelector('.report')).toBeNull();
  });
});

describe('answerParts', () => {
  it('splits text and citation marks', () => {
    expect(answerParts('Held [2]. Policy [3, 5].')).toEqual([
      { kind: 'text', text: 'Held ' },
      { kind: 'cite', ids: [2] },
      { kind: 'text', text: '. Policy ' },
      { kind: 'cite', ids: [3, 5] },
      { kind: 'text', text: '.' },
    ]);
  });
});

import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

/** A numbered source an answer cites as `[n]`. */
export interface AssistantCitation {
  readonly id: number;
  readonly kind: 'PAYMENT' | 'EVIDENCE' | 'POLICY';
  /** e.g. `corpus/screening-policy.md#4.2` or `case/<id>#evidence/0` */
  readonly ref: string;
  readonly version: string | null;
}

/** `POST /api/v1/cases/{caseId}/assistant/explain` and `/draft-report`. */
export interface AssistantAnswer {
  /** Plain text from the model, already checked for citations. Shown escaped, never as HTML. */
  readonly answer: string;
  readonly citations: readonly AssistantCitation[];
  readonly dontKnow: boolean;
  readonly injectionFlagged: boolean;
  readonly modelVersion: string;
  readonly interactionId: string;
}

/** `GET`/`PUT /api/v1/cases/{caseId}/report-draft`. */
export interface ReportDraft {
  readonly caseId: string;
  readonly status: string | null;
  readonly text: string;
  readonly updatedBy: string;
  readonly updatedAt: string;
}

/** The assistant only reads: none of these calls changes the case, except saving a draft. */
@Injectable({ providedIn: 'root' })
export class AssistantApi {
  private readonly http = inject(HttpClient);

  explain(caseId: string, question: string): Observable<AssistantAnswer> {
    return this.http.post<AssistantAnswer>(`/api/v1/cases/${caseId}/assistant/explain`, {
      question: question.trim() || null,
    });
  }

  draftReport(caseId: string): Observable<AssistantAnswer> {
    return this.http.post<AssistantAnswer>(`/api/v1/cases/${caseId}/assistant/draft-report`, {});
  }

  reportDraft(caseId: string): Observable<ReportDraft> {
    return this.http.get<ReportDraft>(`/api/v1/cases/${caseId}/report-draft`);
  }

  saveReportDraft(caseId: string, text: string): Observable<ReportDraft> {
    return this.http.put<ReportDraft>(`/api/v1/cases/${caseId}/report-draft`, { text });
  }
}

/** One piece of an answer: plain text, or a citation mark pointing to sources. */
export type AnswerPart =
  | { readonly kind: 'text'; readonly text: string }
  | { readonly kind: 'cite'; readonly ids: readonly number[] };

/** Splits an answer at its `[n]` / `[n, m]` marks, so marks become buttons and text stays text. */
export function answerParts(answer: string): AnswerPart[] {
  const parts: AnswerPart[] = [];
  const mark = /\[(\d{1,3}(?:\s*,\s*\d{1,3})*)\]/g;
  let last = 0;
  for (const m of answer.matchAll(mark)) {
    if (m.index > last) {
      parts.push({ kind: 'text', text: answer.slice(last, m.index) });
    }
    parts.push({ kind: 'cite', ids: m[1].split(',').map((n) => Number(n.trim())) });
    last = m.index + m[0].length;
  }
  if (last < answer.length) {
    parts.push({ kind: 'text', text: answer.slice(last) });
  }
  return parts;
}

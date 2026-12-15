import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export interface CaseSummary {
  readonly caseId: string;
  readonly paymentId: string;
  readonly status: string;
  readonly riskScore: string;
  readonly holdReasons: readonly string[];
  readonly openedAt: string;
}

export interface QueuePage {
  readonly items: readonly CaseSummary[];
  readonly page: number;
  readonly size: number;
  readonly total: number;
}

export type CaseActionKind = 'CLEAR' | 'ESCALATE';

export interface ActionResult {
  readonly caseId: string;
  readonly status: string;
  readonly approvalId: string | null;
}

export interface PendingApproval {
  readonly approvalId: string;
  readonly caseId: string;
  readonly paymentId: string;
  readonly proposed: CaseActionKind;
  readonly maker: string;
  readonly makerComment: string;
  readonly riskScore: string;
  readonly holdReasons: readonly string[];
  readonly requestedAt: string;
}

export interface PartyDetail {
  readonly name: string;
  readonly nameLatin: string;
  readonly accountMasked: string;
  /** Full number: only the case screen gets it (FR-CAS-07); null for older payments. */
  readonly account: string | null;
  readonly country: string;
  readonly birthYear: number | null;
  readonly nationality: string | null;
}

export interface CaseDetail {
  readonly caseId: string;
  readonly paymentId: string;
  readonly decisionId: string | null;
  /** Set when the case comes from re-screening after a list update (US-03). */
  readonly listMatch: {
    readonly listVersion: string;
    readonly entryRef: string;
    readonly party: 'DEBTOR' | 'CREDITOR';
  } | null;
  readonly status: string;
  readonly riskScore: string;
  readonly holdReasons: readonly string[];
  readonly openedAt: string;
  readonly payment: {
    readonly endToEndId: string;
    readonly amount: string;
    readonly currency: string;
    readonly channel: string;
    readonly remittanceInfo: string | null;
    readonly receivedAt: string;
    readonly debtor: PartyDetail;
    readonly creditor: PartyDetail;
  } | null;
  readonly decision: {
    readonly outcome: string;
    readonly decidedAt: string;
    readonly listVersions: readonly string[];
    readonly ruleVersion: string;
    readonly modelVersion: string;
    readonly monitoringVersion: string;
  } | null;
  readonly evidence: readonly {
    readonly party: 'DEBTOR' | 'CREDITOR';
    readonly listVersion: string;
    readonly entryRef: string;
    readonly matchedName: string;
    readonly matchedTokens: readonly string[];
    readonly matcherScores: Readonly<Record<string, string>>;
    readonly nameScore: string;
    readonly adjustments: readonly { kind: string; delta: string; detail: string }[];
    readonly finalScore: string;
    readonly hit: boolean;
  }[];
  /** Behaviour rules that fired (US-18); detail is in English, from the server. */
  readonly ruleHits: readonly {
    readonly rule: 'VELOCITY' | 'STRUCTURING' | 'NEW_HIGH_RISK_COUNTRY' | 'ANOMALY';
    readonly detail: string;
  }[];
  readonly actions: readonly {
    readonly actionId: string;
    readonly action: CaseActionKind;
    readonly actor: string;
    readonly comment: string;
    readonly risky: boolean;
    readonly at: string;
  }[];
  readonly approvals: readonly {
    readonly approvalId: string;
    readonly proposed: CaseActionKind;
    readonly maker: string;
    readonly requestedAt: string;
    readonly checker: string | null;
    readonly result: 'APPROVE' | 'REJECT' | null;
    readonly comment: string | null;
    readonly decidedAt: string | null;
  }[];
}

/** Calls the cases API (`GET /api/v1/cases`); the auth interceptor adds the token. */
@Injectable({ providedIn: 'root' })
export class CasesApi {
  private readonly http = inject(HttpClient);

  /** Without statuses the server returns the cases that still need an analyst. */
  queue(page = 0, size = 50, statuses: readonly string[] = []): Observable<QueuePage> {
    let params = new HttpParams().set('page', page).set('size', size);
    for (const s of statuses) {
      params = params.append('status', s);
    }
    return this.http.get<QueuePage>('/api/v1/cases', { params });
  }

  detail(caseId: string): Observable<CaseDetail> {
    return this.http.get<CaseDetail>(`/api/v1/cases/${caseId}`);
  }

  act(caseId: string, action: CaseActionKind, comment: string): Observable<ActionResult> {
    return this.http.post<ActionResult>(`/api/v1/cases/${caseId}/actions`, { action, comment });
  }

  pendingApprovals(): Observable<readonly PendingApproval[]> {
    return this.http.get<readonly PendingApproval[]>('/api/v1/approvals');
  }

  decide(
    approvalId: string,
    result: 'APPROVE' | 'REJECT',
    comment: string,
  ): Observable<ActionResult> {
    return this.http.post<ActionResult>(`/api/v1/approvals/${approvalId}`, { result, comment });
  }
}

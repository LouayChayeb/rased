import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

/** Shapes of the read-only console endpoints (docs/03-architecture/API_SPECIFICATION.md). */

export interface PartyRow {
  readonly name: string;
  readonly accountMasked: string;
  readonly country: string;
}

export interface PaymentRow {
  readonly paymentId: string;
  readonly decisionId: string;
  readonly endToEndId: string | null;
  readonly receivedAt: string | null;
  readonly amount: string | null;
  readonly currency: string | null;
  readonly channel: string | null;
  readonly debtor: PartyRow | null;
  readonly creditor: PartyRow | null;
  readonly outcome: 'PASS' | 'HOLD';
  readonly riskScore: string;
  readonly holdReasons: readonly string[];
  readonly decidedAt: string;
}

export interface PaymentPage {
  readonly items: readonly PaymentRow[];
  readonly page: number;
  readonly size: number;
  readonly total: number;
}

export interface PaymentFilter {
  readonly outcome: '' | 'PASS' | 'HOLD';
  readonly from: string;
  readonly to: string;
  readonly q: string;
}

export interface Dashboard {
  readonly from: string;
  readonly to: string;
  readonly screened: { readonly total: number; readonly passed: number; readonly held: number };
  readonly holdReasons: Readonly<Record<string, number>>;
  readonly hourly: readonly {
    readonly start: string;
    readonly passed: number;
    readonly held: number;
  }[];
  readonly riskHistogram: readonly number[];
  readonly cases: Readonly<Record<string, number>>;
  readonly approvalsWaiting: number;
  readonly listVersions: readonly string[];
}

export interface AuditRow {
  readonly seq: number;
  readonly eventType: string;
  readonly actor: string;
  readonly at: string;
  readonly listVersion: string;
  readonly ruleVersion: string;
  readonly modelVersion: string;
  readonly payload: unknown;
  readonly prevHash: string;
  readonly hash: string;
  readonly hashMatches: boolean;
  readonly linked: boolean;
}

export interface AuditPage {
  readonly items: readonly AuditRow[];
  readonly total: number;
  readonly nextBefore: number | null;
}

export type GraphKind = 'PARTY' | 'ACCOUNT' | 'PAYMENT';

export interface ApiGraph {
  readonly focus: string;
  readonly nodes: readonly {
    readonly id: string;
    readonly type: 'party' | 'account' | 'payment' | 'country' | 'listed';
    readonly label: string;
    readonly props: Readonly<Record<string, string>>;
  }[];
  readonly edges: readonly {
    readonly id: string;
    readonly source: string;
    readonly target: string;
    readonly relation: string;
  }[];
  readonly truncated: boolean;
}

export interface ListEntryRow {
  readonly sourceRef: string;
  readonly entityType: string;
  readonly primaryName: string;
  readonly aliases: readonly string[];
  readonly birthYear: number | null;
  readonly nationalities: readonly string[];
}

export interface ListEntryPage {
  readonly items: readonly ListEntryRow[];
  readonly page: number;
  readonly size: number;
  readonly total: number;
}

export interface SystemHealth {
  readonly status: string;
  readonly checkedAt: string;
  readonly components: readonly {
    readonly name: string;
    readonly status: string;
    readonly millis: number;
  }[];
}

/** A date input's day as an ISO instant at local midnight (end: the next midnight). */
export function dayStart(day: string, next = false): string {
  const d = new Date(day + 'T00:00:00');
  if (next) {
    d.setDate(d.getDate() + 1);
  }
  return d.toISOString();
}

@Injectable({ providedIn: 'root' })
export class ConsoleApi {
  private readonly http = inject(HttpClient);

  payments(f: PaymentFilter, page: number, size: number): Observable<PaymentPage> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (f.outcome) params = params.set('outcome', f.outcome);
    if (f.from) params = params.set('from', dayStart(f.from));
    if (f.to) params = params.set('to', dayStart(f.to, true));
    if (f.q.trim()) params = params.set('q', f.q.trim());
    return this.http.get<PaymentPage>('/api/v1/payments', { params });
  }

  dashboard(hours: number): Observable<Dashboard> {
    return this.http.get<Dashboard>('/api/v1/dashboard', { params: { hours } });
  }

  audit(before: number | null, type: string, actor: string, size = 50): Observable<AuditPage> {
    let params = new HttpParams().set('size', size);
    if (before !== null) params = params.set('before', before);
    if (type) params = params.set('type', type);
    if (actor.trim()) params = params.set('actor', actor.trim());
    return this.http.get<AuditPage>('/api/v1/audit/entries', { params });
  }

  auditTypes(): Observable<string[]> {
    return this.http.get<string[]>('/api/v1/audit/event-types');
  }

  graph(kind: GraphKind, key: string): Observable<ApiGraph> {
    return this.http.get<ApiGraph>('/api/v1/entities/graph', { params: { kind, key } });
  }

  listEntries(versionId: string, q: string, page: number, size = 50): Observable<ListEntryPage> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (q.trim()) params = params.set('q', q.trim());
    return this.http.get<ListEntryPage>(
      `/api/v1/lists/versions/${encodeURIComponent(versionId)}/entries`,
      { params },
    );
  }

  systemHealth(): Observable<SystemHealth> {
    return this.http.get<SystemHealth>('/api/v1/system/health');
  }
}

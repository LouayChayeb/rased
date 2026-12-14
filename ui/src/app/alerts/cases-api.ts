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

/** Calls the cases API (`GET /api/v1/cases`); the auth interceptor adds the token. */
@Injectable({ providedIn: 'root' })
export class CasesApi {
  private readonly http = inject(HttpClient);

  queue(page = 0, size = 50): Observable<QueuePage> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http.get<QueuePage>('/api/v1/cases', { params });
  }
}

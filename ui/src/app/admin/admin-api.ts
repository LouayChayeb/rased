import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

/** One row of `GET /api/v1/lists/versions` (US-04, FR-LST-05). */
export interface ListVersionSummary {
  readonly versionId: string;
  readonly source: string;
  readonly sequence: number;
  readonly downloadedAt: string;
  readonly checksumSha256: string;
  readonly sourceUrl: string;
  readonly entryCount: number;
  readonly added: number;
  readonly removed: number;
  readonly current: boolean;
}

/** Answer of `POST /api/v1/audit/verify` (FR-AUD-02). */
export interface ChainCheck {
  readonly valid: boolean;
  readonly checked: number;
  readonly firstBrokenSeq: number | null;
  readonly problem: string | null;
  readonly lastHash: string | null;
}

/** Admin-only calls; the server refuses them for anyone else (AC-US-04.2). */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly http = inject(HttpClient);

  listVersions(): Observable<readonly ListVersionSummary[]> {
    return this.http.get<readonly ListVersionSummary[]>('/api/v1/lists/versions');
  }

  /** Starts downloading every list now (`202`); new versions show up in listVersions() when done. */
  refreshLists(): Observable<{ readonly status: 'STARTED' | 'ALREADY_RUNNING' }> {
    return this.http.post<{ readonly status: 'STARTED' | 'ALREADY_RUNNING' }>(
      '/api/v1/lists/refresh',
      null,
    );
  }

  verifyAuditChain(): Observable<ChainCheck> {
    return this.http.post<ChainCheck>('/api/v1/audit/verify', null);
  }
}

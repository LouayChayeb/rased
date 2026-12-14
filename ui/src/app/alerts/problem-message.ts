import { HttpErrorResponse } from '@angular/common/http';

/**
 * A short sentence for an API error. The server's problem details already carry a safe
 * explanation (`detail`); this falls back to a generic one.
 */
export function problemMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const detail = (error.error as { detail?: unknown } | null)?.detail;
    if (typeof detail === 'string' && detail.length > 0) {
      return detail;
    }
    if (error.status === 0) {
      return $localize`:@@error.offline:The server can't be reached. Check your connection.`;
    }
  }
  return $localize`:@@error.generic:Something went wrong. Try again.`;
}

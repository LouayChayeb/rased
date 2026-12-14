import { computed, inject, Injectable } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { map, switchMap } from 'rxjs';

export type Role = 'analyst' | 'supervisor' | 'admin';

const ROLES: readonly Role[] = ['analyst', 'supervisor', 'admin'];

export interface User {
  readonly name: string;
  readonly roles: readonly Role[];
}

/**
 * Reads the signed-in user's name and roles from the access token, to show the right menus. This
 * is for display only: the backend checks the token's roles on every call, so hiding a button
 * here is a convenience, not a protection.
 */
export function userFromAccessToken(token: string | null | undefined): User | null {
  if (!token) {
    return null;
  }
  const payload = decodePayload(token);
  if (!payload) {
    return null;
  }
  const realmRoles = (payload['realm_access'] as { roles?: unknown } | undefined)?.roles;
  const roles = Array.isArray(realmRoles) ? ROLES.filter((r) => realmRoles.includes(r)) : [];
  const name = [payload['preferred_username'], payload['sub']].find(
    (v): v is string => typeof v === 'string' && v.length > 0,
  );
  return { name: name ?? '?', roles };
}

function decodePayload(token: string): Record<string, unknown> | null {
  const part = token.split('.')[1];
  if (!part) {
    return null;
  }
  try {
    const base64 = part.replace(/-/g, '+').replace(/_/g, '/');
    const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
    const bytes = Uint8Array.from(atob(padded), (c) => c.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>;
  } catch {
    return null;
  }
}

/** The signed-in user, as a signal; null when signed out. */
@Injectable({ providedIn: 'root' })
export class CurrentUser {
  private readonly oidc = inject(OidcSecurityService);

  readonly user = toSignal(
    this.oidc.isAuthenticated$.pipe(
      switchMap(() => this.oidc.getAccessToken()),
      map((token) => userFromAccessToken(token)),
    ),
    { initialValue: null },
  );

  readonly signedIn = computed(() => this.user() !== null);

  hasRole(role: Role): boolean {
    return this.user()?.roles.includes(role) ?? false;
  }

  login(): void {
    this.oidc.authorize();
  }

  logout(): void {
    this.oidc.logoff().subscribe();
  }
}

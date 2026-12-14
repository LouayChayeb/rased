import { userFromAccessToken } from './current-user';

function token(payload: object): string {
  const json = new TextEncoder().encode(JSON.stringify(payload));
  const base64 = btoa(String.fromCharCode(...json))
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '');
  return `header.${base64}.signature`;
}

describe('userFromAccessToken', () => {
  it('reads the name and the Rased roles, ignoring Keycloak own roles', () => {
    const user = userFromAccessToken(
      token({
        sub: 'id-1',
        preferred_username: 'supervisor1',
        realm_access: { roles: ['offline_access', 'supervisor', 'default-roles-rased'] },
      }),
    );

    expect(user).toEqual({ name: 'supervisor1', roles: ['supervisor'] });
  });

  it('handles non-ASCII names', () => {
    expect(userFromAccessToken(token({ preferred_username: 'سنية' }))?.name).toBe('سنية');
  });

  it('gives no roles when the token has none', () => {
    expect(userFromAccessToken(token({ sub: 'id-2' }))).toEqual({ name: 'id-2', roles: [] });
  });

  it('gives no user for a missing or broken token', () => {
    expect(userFromAccessToken(null)).toBeNull();
    expect(userFromAccessToken('')).toBeNull();
    expect(userFromAccessToken('not-a-jwt')).toBeNull();
    expect(userFromAccessToken('a.%%%.c')).toBeNull();
  });
});

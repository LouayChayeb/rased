package com.rased;

/**
 * The three user roles (FR-SEC-02) and the role of payment channels (FR-SEC-03). Names match the
 * realm roles in infra/keycloak/rased-realm.json.
 */
public final class Roles {

    public static final String ANALYST = "analyst";
    public static final String SUPERVISOR = "supervisor";
    public static final String ADMIN = "admin";

    /**
     * Given to the payment channels' client (its "service account"), so their client-credentials
     * token can send payments. A role rather than an OAuth2 scope: Keycloak only puts scopes in a
     * token through client scopes, and defining one in the realm file would drop Keycloak's
     * built-in ones (KNOWN_LIMITATIONS).
     */
    public static final String CHANNEL = "channel";

    private Roles() {}
}

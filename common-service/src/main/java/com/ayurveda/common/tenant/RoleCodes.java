package com.ayurveda.common.tenant;

/**
 * Well-known role codes carried in the JWT {@code role} claim.
 * Tenant users carry their tenant role code; the platform head carries {@link #PLATFORM_SUPER_ADMIN}.
 */
public final class RoleCodes {

    public static final String PLATFORM_SUPER_ADMIN = "SUPER_ADMIN";
    public static final String ADMIN = "ADMIN";
    public static final String DOCTOR = "DOCTOR";

    private RoleCodes() {
    }
}

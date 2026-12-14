/**
 * Shared value types used by every module ({@code Money}, {@code PartyName}, {@code Versions}...).
 *
 * <p>An "open" module: all its types are visible to other modules. Keep it small and free of
 * business logic and framework code.
 */
@org.springframework.modulith.ApplicationModule(type = org.springframework.modulith.ApplicationModule.Type.OPEN)
package com.rased.shared;

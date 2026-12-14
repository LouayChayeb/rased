/**
 * Receives payments (REST and Kafka), validates them and makes intake idempotent (FR-INT).
 *
 * <p>Other modules may only use this module's {@code api} package and its published events.
 * Layout inside the module: {@code api}, {@code domain}, {@code application}, {@code port},
 * {@code adapter.in}, {@code adapter.out} (see docs/03-architecture/COMPONENT_DESIGN.md).
 */
@org.springframework.modulith.ApplicationModule
package com.rased.intake;

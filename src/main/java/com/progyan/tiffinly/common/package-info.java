/**
 * Cross-cutting building blocks shared by every module: configuration, exceptions,
 * money arithmetic (long paisa), the injectable clock and business-day calculation,
 * and the UUIDv7 identifier generator.
 *
 * <p>No feature module may depend on another module's internals; only this package
 * is public to all of them. See {@code wiki/architecture.md}.
 */
package com.progyan.tiffinly.common;

/**
 * Report data that TestNG makes for its built-in reporters. The reporters share this data, so each
 * one does not build it again.
 *
 * <p>This package is internal. The {@code Export-Package} list in {@code
 * testng/testng-build.gradle.kts} leaves it out on purpose. That list is written by hand. The
 * classes are in the jar, and the built-in reporters in {@code org.testng.reporters} and {@code
 * org.testng.reporters.jq} can use them. But no OSGi bundle can import them, and nothing here is
 * API.
 */
@NullMarked
package org.testng.internal.reporters;

import org.jspecify.annotations.NullMarked;

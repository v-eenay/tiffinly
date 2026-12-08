/**
 * Daily token allocation: one sequence per branch and business date, consumed inside
 * the order-creation transaction so a rollback also releases the number.
 */
package com.progyan.tiffinly.tokens;

/**
 * Printer gateway, receipt formatter/encoder and the durable print-job worker. Jobs
 * are persisted with the order; hardware failure never rolls back a committed order.
 *
 * <p>The queue row is written in the order transaction through the
 * {@code orders.OrderPrintQueue} port, and only a committed row is printed.
 */
package com.progyan.tiffinly.hardware.printer;

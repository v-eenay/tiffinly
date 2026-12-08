/**
 * Printer gateway, receipt formatter/encoder and the durable print-job worker. Jobs
 * are persisted with the order; hardware failure never rolls back a committed order.
 */
package com.progyan.tiffinly.hardware.printer;

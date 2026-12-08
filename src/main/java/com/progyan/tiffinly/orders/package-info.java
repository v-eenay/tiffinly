/**
 * Order orchestration: transactional creation, item/price snapshots, the status
 * state machine and status history.
 *
 * <p>Orchestrates creation through the {@code tokens}, {@code menu} and
 * {@code payments} interfaces. Other modules reach orders through the service
 * interface, never the repository.
 */
package com.progyan.tiffinly.orders;

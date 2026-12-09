package com.progyan.tiffinly.tokens;

import java.time.LocalDate;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Allocates inside the caller's transaction. {@code MANDATORY} makes a missing
 * transaction an error instead of silently consuming a number that cannot roll back
 * with the order.
 */
@Service
public class TokenServiceImpl implements TokenService {

    private final JdbcTokenRepository repository;

    TokenServiceImpl(JdbcTokenRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextToken(String branchId, LocalDate businessDate) {
        Objects.requireNonNull(branchId, "branchId");
        Objects.requireNonNull(businessDate, "businessDate");
        return repository.next(branchId, businessDate);
    }
}

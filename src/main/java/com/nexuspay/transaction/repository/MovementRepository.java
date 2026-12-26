package com.nexuspay.transaction.repository;

import com.nexuspay.transaction.entity.Movement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

public interface MovementRepository extends Repository<Movement, UUID> {

    @Transactional(propagation = Propagation.MANDATORY)
    Movement save(Movement movement);

    Page<Movement> findByAccountIdOrderByCreatedAtDescIdDesc(UUID accountId, Pageable pageable);
}

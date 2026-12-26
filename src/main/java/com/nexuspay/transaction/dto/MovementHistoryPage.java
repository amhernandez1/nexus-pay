package com.nexuspay.transaction.dto;

import com.nexuspay.transaction.entity.Movement;
import org.springframework.data.domain.Page;

import java.util.List;

public record MovementHistoryPage(
        List<MovementResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last
) {
    public static MovementHistoryPage from(Page<Movement> movements) {
        List<MovementResponse> content = movements.getContent().stream().map(MovementResponse::from).toList();
        int page = movements.getNumber();
        int totalPages = movements.getTotalPages();
        return new MovementHistoryPage(content, page, movements.getSize(), movements.getTotalElements(),
                totalPages, page == 0, page >= totalPages - 1);
    }
}

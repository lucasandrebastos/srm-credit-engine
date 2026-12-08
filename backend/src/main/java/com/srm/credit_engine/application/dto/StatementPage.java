package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.application.port.out.StatementEntry;
import java.util.List;

public record StatementPage(
        List<StatementEntry> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}

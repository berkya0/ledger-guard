package com.berkaykomur.auditorservice.dto.external;

import java.util.List;

public record PageResponse<T>(
        List<T> content,
        int number,
        int totalPages,
        boolean last
) {}
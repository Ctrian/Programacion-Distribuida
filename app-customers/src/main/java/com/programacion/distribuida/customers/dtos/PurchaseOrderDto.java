package com.programacion.distribuida.customers.dtos;

import java.time.LocalDateTime;
import java.util.List;

public record PurchaseOrderDto(Long id, LocalDateTime placedOn, LocalDateTime deliveredOn,
                               Integer status, Integer total, List<LineItemDto> items) {
    public record LineItemDto(Integer idx, Integer quantity, BookDto book) {}
}

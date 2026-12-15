package com.programacion.distribuida.customers.dtos;

import java.math.BigDecimal;
import java.util.List;

public record BookDto(String isbn, String title, BigDecimal price, List<AuthorDto> authors) {
    public record AuthorDto(Long id, String name) {}
}

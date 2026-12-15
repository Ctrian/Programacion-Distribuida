package com.programacion.distribuida.customers.dtos;

import java.util.List;

public record CustomerDto(Long id, String name, String email, List<PurchaseOrderDto> orders) {}

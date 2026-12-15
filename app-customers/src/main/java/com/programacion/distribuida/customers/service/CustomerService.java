package com.programacion.distribuida.customers.service;

import com.programacion.distribuida.customers.dtos.CustomerDto;
import com.programacion.distribuida.customers.dtos.CustomerSummaryDto;
import java.util.List;
import java.util.Optional;

public interface CustomerService {
    List<CustomerSummaryDto> findAll();
    Optional<CustomerDto> findById(Long id);
}

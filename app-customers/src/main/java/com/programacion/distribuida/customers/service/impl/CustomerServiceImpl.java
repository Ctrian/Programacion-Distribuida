package com.programacion.distribuida.customers.service.impl;

import com.programacion.distribuida.customers.clients.BookRestClient;
import com.programacion.distribuida.customers.db.PurchaseOrder;
import com.programacion.distribuida.customers.dtos.*;
import com.programacion.distribuida.customers.dtos.PurchaseOrderDto.LineItemDto;
import com.programacion.distribuida.customers.repo.CustomerRepository;
import com.programacion.distribuida.customers.repo.PurchaseOrderRepository;
import com.programacion.distribuida.customers.service.CustomerService;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.ServiceUnavailableException;
import jakarta.ws.rs.WebApplicationException;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import java.util.*;

@ApplicationScoped
public class CustomerServiceImpl implements CustomerService {
    private final CustomerRepository customers;
    private final PurchaseOrderRepository orders;
    private final BookRestClient books;

    public CustomerServiceImpl(CustomerRepository customers, PurchaseOrderRepository orders,
                               @RestClient BookRestClient books) {
        this.customers = customers;
        this.orders = orders;
        this.books = books;
    }

    @Override
    public List<CustomerSummaryDto> findAll() {
        return customers.listAll(Sort.by("id")).stream()
                .map(c -> new CustomerSummaryDto(c.id, c.name, c.email))
                .toList();
    }

    @Override
    public Optional<CustomerDto> findById(Long id) {
        return customers.findByIdOptional(id).map(customer -> {
            // Un ISBN repetido en varios pedidos requiere una sola llamada por consulta.
            Map<String, BookDto> byIsbn = new HashMap<>();
            var details = orders.findByCustomer(id).stream()
                    .map(order -> toDto(order, byIsbn))
                    .toList();
            return new CustomerDto(customer.id, customer.name, customer.email, details);
        });
    }

    private PurchaseOrderDto toDto(PurchaseOrder order, Map<String, BookDto> byIsbn) {
        var items = order.items.stream()
                .map(item -> new LineItemDto(item.id.idx(), item.quantity,
                        byIsbn.computeIfAbsent(item.bookIsbn, this::findBook)))
                .toList();
        return new PurchaseOrderDto(order.id, order.placedOn, order.deliveredOn,
                order.status, order.total, items);
    }

    private BookDto findBook(String isbn) {
        try {
            return books.findByIsbn(isbn);
        } catch (ProcessingException | WebApplicationException ex) {
            // Un error de app-books no significa que el cliente no exista.
            throw new ServiceUnavailableException("No se pudo consultar app-books", 5L, ex);
        }
    }
}

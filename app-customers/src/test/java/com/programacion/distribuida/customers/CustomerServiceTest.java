package com.programacion.distribuida.customers;

import com.programacion.distribuida.customers.clients.BookRestClient;
import com.programacion.distribuida.customers.db.Customer;
import com.programacion.distribuida.customers.db.LineItem;
import com.programacion.distribuida.customers.db.PurchaseOrder;
import com.programacion.distribuida.customers.dtos.BookDto;
import com.programacion.distribuida.customers.repo.CustomerRepository;
import com.programacion.distribuida.customers.repo.PurchaseOrderRepository;
import com.programacion.distribuida.customers.service.impl.CustomerServiceImpl;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CustomerServiceTest {
    private final CustomerRepository customers = new CustomerRepository() {
        @Override
        public Optional<Customer> findByIdOptional(Long id) {
            if (id != 1L) return Optional.empty();
            var customer = new Customer();
            customer.id = id;
            customer.name = "Ana";
            return Optional.of(customer);
        }
    };

    private CustomerServiceImpl service(List<PurchaseOrder> orders, BookRestClient books) {
        var repository = new PurchaseOrderRepository() {
            @Override
            public List<PurchaseOrder> findByCustomer(Long id) {
                assertEquals(1L, id);
                return orders;
            }
        };
        return new CustomerServiceImpl(customers, repository, books);
    }

    @Test
    void unknownCustomer() {
        var service = service(List.of(), isbn -> fail("No debe consultar libros"));
        assertTrue(service.findById(999L).isEmpty());
    }

    @Test
    void customerWithoutOrders() {
        var service = service(List.of(), isbn -> fail("No debe consultar libros"));
        var customer = service.findById(1L).orElseThrow();
        assertEquals("Ana", customer.name());
        assertTrue(customer.orders().isEmpty());
    }

    @Test
    void repeatedIsbnIsFetchedOncePerRequest() {
        var requests = new ArrayList<String>();
        var service = service(List.of(order(101L, 2), order(102L, 1)), isbn -> {
            requests.add(isbn);
            return new BookDto(isbn, "Effective Java", BigDecimal.valueOf(45), List.of());
        });

        var orders = service.findById(1L).orElseThrow().orders();
        assertEquals(2, orders.size());
        assertEquals(2, orders.getFirst().items().getFirst().quantity());
        assertEquals(1, orders.getLast().items().getFirst().quantity());
        assertEquals("Effective Java", orders.getLast().items().getFirst().book().title());
        assertEquals(List.of("978-0134686097"), requests);
        service.findById(1L);
        assertEquals(2, requests.size());
    }

    private PurchaseOrder order(Long id, int quantity) {
        var item = new LineItem();
        item.id = new LineItem.Id(id, 0);
        item.bookIsbn = "978-0134686097";
        item.quantity = quantity;
        var order = new PurchaseOrder();
        order.id = id;
        order.items = List.of(item);
        return order;
    }
}

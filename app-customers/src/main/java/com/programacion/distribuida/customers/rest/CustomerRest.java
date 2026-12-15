package com.programacion.distribuida.customers.rest;

import com.programacion.distribuida.customers.dtos.CustomerDto;
import com.programacion.distribuida.customers.dtos.CustomerSummaryDto;
import com.programacion.distribuida.customers.service.CustomerService;
import io.smallrye.stork.Stork;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import java.time.Duration;
import java.util.List;

@Path("/customers")
@Produces(MediaType.APPLICATION_JSON)
public class CustomerRest {
    private final CustomerService customers;

    public CustomerRest(CustomerService customers) {
        this.customers = customers;
    }

    @GET
    public List<CustomerSummaryDto> findAll() {
        return customers.findAll();
    }

    @GET
    @Path("/{id}")
    public CustomerDto findById(@PathParam("id") Long id) {
        return customers.findById(id).orElseThrow(NotFoundException::new);
    }

    @GET
    @Path("/test")
    @Produces(MediaType.TEXT_PLAIN)
    public String test() {
        var instance = Stork.getInstance().getService("app-books")
                .selectInstance()
                .ifNoItem().after(Duration.ofSeconds(5)).fail()
                .onFailure().transform(ex -> new ServiceUnavailableException("app-books no disponible", 5L, ex))
                .await().indefinitely();
        return "app-books: %s:%d".formatted(instance.getHost(), instance.getPort());
    }
}

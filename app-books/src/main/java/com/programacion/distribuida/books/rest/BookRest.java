package com.programacion.distribuida.books.rest;

import com.programacion.distribuida.books.dtos.BookDto;
import com.programacion.distribuida.books.service.BookService;
import io.smallrye.stork.Stork;
import io.smallrye.stork.api.Service;
import io.smallrye.stork.api.ServiceInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.List;

@Path("/books")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class BookRest {

    final BookService bookService;

    @Inject
    public BookRest(BookService bookService) {
        this.bookService = bookService;
    }

    @GET
    public List<BookDto> findAll() {
        List<BookDto> books = bookService.findAll();
        int port = selectAuthorInstance().getPort();
        books.forEach(book -> book.setTitle("%s (%d)".formatted(book.getTitle(), port)));
        return books;
    }

    @GET
    @Path("/{isbn}")
    public Response getById(@PathParam("isbn") String isbn) {
        return bookService.findByIdOptional(isbn)
                .map(Response::ok)
                .orElse(Response.status(Response.Status.NOT_FOUND))
                .build();
    }

    @GET
    @Path("/test")
    public String test() {
        ServiceInstance serviceInstance = selectAuthorInstance();
        var ser = "Selected instance: %s:%d".formatted(serviceInstance.getHost(), serviceInstance.getPort());

        System.out.println(ser);

        return ser;
    }

    private ServiceInstance selectAuthorInstance() {
        Stork stork = Stork.getInstance();

        // imprimir el contenido del registro de servicios
//        Map<String, Service> servicios = stork.getServices();
//
//        servicios.forEach((String name, Service services) -> {
//            System.out.println("--------------------------");
//            System.out.println("Service name: " + name);
//            services.getInstances()
//
//                    .subscribe()
//                    .with(list -> {
//                        for(var it:list) {
//                            System.out.println("Instance: " + it.getHost() + " : "+it.getPort());
//                        }
//                    });
//        });

        // buscar un servicio: authors-api
        Service service = stork.getService("authors-api");

        List<ServiceInstance> instances = service.getInstances().await().indefinitely();

        return service.getLoadBalancer().selectServiceInstance(instances);
    }

}

package com.programacion.distribuida.authors.rest;

import com.programacion.distribuida.authors.db.Author;
import com.programacion.distribuida.authors.repo.AuthorRepository;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.List;

@Path("/authors")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Transactional
public class AuthorRest {

    @Inject
    @ConfigProperty(name = "quarkus.http.port")
    Integer serverPort;

    final AuthorRepository authorRepository;

    public AuthorRest(AuthorRepository authorRepository) {
        this.authorRepository = authorRepository;
    }

    @GET
    public List<Author> getAllAuthors() {
        return authorRepository.listAll()
                .stream()
                .map(this::withInstancePort)
                .toList();
    }

    @GET
    @Path("/{id}")
    public Response getById(@PathParam("id") Long id) {

        return authorRepository.findByIdOptional(id)
                .map(this::withInstancePort)
                .map(Response::ok)
                .orElse(Response.status(Response.Status.NOT_FOUND))
                .build();
    }

    @GET
    @Path("/find/{isbn}")
    public List<Author> findByBook(@PathParam("isbn") String isbn) {
        return authorRepository.findByBook(isbn)
                .stream()
                .map(this::withInstancePort)
                .toList();
    }

    private Author withInstancePort(Author author) {
        // El puerto identifica la réplica en el JSON. La copia evita escribir el sufijo en PostgreSQL.
        var result = new Author();
        result.setId(author.getId());
        result.setName("%s (%d)".formatted(author.getName(), serverPort));
        return result;
    }
}

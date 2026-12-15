package com.programacion.distribuida.books.service.impl;

import com.programacion.distribuida.books.clients.AuthorRestClient;
import com.programacion.distribuida.books.db.Book;
import com.programacion.distribuida.books.dtos.BookDto;
import com.programacion.distribuida.books.repo.BookRepository;
import com.programacion.distribuida.books.service.BookService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
@Transactional
public class BookServiceImpl implements BookService {

    private final BookRepository bookRepository;
    private final AuthorRestClient authorRestClient;

    @Inject
    public BookServiceImpl(BookRepository bookRepository, @RestClient AuthorRestClient authorRestClient) {
        this.bookRepository = bookRepository;
        this.authorRestClient = authorRestClient;
    }

    private BookDto toDtoWithAuthors(Book book) {
        // Cada llamada sale de app-books hacia la instancia de app-authors que elige Stork.
        return BookDto.builder()
                .isbn(book.getIsbn())
                .title(book.getTitle())
                .price(book.getPrice())
                .inventorySold(book.getInventory()!=null? book.getInventory().getSold():0)
                .inventorySupplied(book.getInventory()!=null? book.getInventory().getSupplied():0)
                .authors(authorRestClient.findByBook(book.getIsbn()))
                .build();
    }

    public List<BookDto> findAll() {
        return bookRepository.streamAll()
                .map(this::toDtoWithAuthors)
                .toList();
    }

    public Optional<BookDto> findByIdOptional(String isbn) {
        // Un ISBN inexistente devuelve 404 sin hacer una llamada innecesaria a autores.
        return bookRepository.findByIdOptional(isbn)
                .map(this::toDtoWithAuthors);
    }
}

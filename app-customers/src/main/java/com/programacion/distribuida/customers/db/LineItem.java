package com.programacion.distribuida.customers.db;

import jakarta.persistence.*;

@Entity
@Table(name = "lineitem")
public class LineItem {
    @Embeddable
    public record Id(@Column(name = "order_id") Long orderId, Integer idx) {}

    @EmbeddedId
    public Id id;
    @Column(name = "book_isbn")
    public String bookIsbn;
    public Integer quantity;
}

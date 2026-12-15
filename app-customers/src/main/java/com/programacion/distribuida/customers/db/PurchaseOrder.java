package com.programacion.distribuida.customers.db;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "purchaseorder")
public class PurchaseOrder {
    @Id
    public Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    public Customer customer;
    @Column(name = "placedon")
    public LocalDateTime placedOn;
    @Column(name = "deliveredon")
    public LocalDateTime deliveredOn;
    public Integer status;
    public Integer total;

    @OneToMany
    @JoinColumn(name = "order_id", insertable = false, updatable = false)
    @OrderBy("id.idx")
    public List<LineItem> items;
}

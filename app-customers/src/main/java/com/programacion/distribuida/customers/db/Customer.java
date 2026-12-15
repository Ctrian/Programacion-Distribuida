package com.programacion.distribuida.customers.db;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "customer")
public class Customer {
    @Id
    public Long id;
    public String name;
    public String email;
    @Version
    public Integer version;
}

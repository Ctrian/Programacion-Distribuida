package com.programacion.distribuida.customers.repo;

import com.programacion.distribuida.customers.db.PurchaseOrder;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;

@ApplicationScoped
public class PurchaseOrderRepository implements PanacheRepository<PurchaseOrder> {
    public List<PurchaseOrder> findByCustomer(Long customerId) {
        return list("""
                select p from PurchaseOrder p left join fetch p.items
                where p.customer.id = ?1 order by p.id
                """, customerId);
    }
}

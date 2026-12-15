-- Ejecutar una vez en books-db, después de las migraciones de app-authors.
-- Si ya existe alguna de estas tablas, PostgreSQL cancela la transacción.
BEGIN;

CREATE TABLE public.customer (
    id bigint PRIMARY KEY,
    name varchar(255) NOT NULL,
    email varchar(255) NOT NULL,
    version integer NOT NULL DEFAULT 1
);

CREATE TABLE public.purchaseorder (
    id bigint PRIMARY KEY,
    customer_id bigint NOT NULL REFERENCES public.customer(id),
    placedon timestamp NOT NULL,
    deliveredon timestamp,
    status integer NOT NULL,
    total integer NOT NULL
);

CREATE TABLE public.lineitem (
    order_id bigint NOT NULL REFERENCES public.purchaseorder(id),
    idx integer NOT NULL,
    book_isbn varchar(255) NOT NULL REFERENCES public.books(isbn),
    quantity integer NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (order_id, idx)
);

INSERT INTO public.customer (id, name, email) VALUES
    (1, 'Ana Pérez', 'ana@example.com'),
    (2, 'Luis Torres', 'luis@example.com');

INSERT INTO public.purchaseorder (id, customer_id, placedon, deliveredon, status, total)
VALUES (101, 1, '2026-12-01 10:00', NULL, 0, 130);

INSERT INTO public.lineitem (order_id, idx, book_isbn, quantity) VALUES
    (101, 0, '978-0134686097', 2),
    (101, 1, '978-0596009205', 1);

COMMIT;

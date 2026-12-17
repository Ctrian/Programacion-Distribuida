# app-books — API de libros e inventario con Quarkus

`app-books` expone consultas de libros mediante Jakarta REST, JSON-B y Hibernate ORM con Panache. Usa Java 25, Quarkus `3.40.1.1`, Lombok `9.8.3` y el wrapper Gradle `9.8.2` compartido con los demás módulos del repositorio.

La API escucha en **8080**. `app-books` lee los libros y el inventario de PostgreSQL (`books-db`, puerto **5434**). Para obtener los autores, su cliente REST usa SmallRye Stork, que descubre en Consul las instancias de `app-authors` y las selecciona por turnos.

## Qué resuelve en Programación Distribuida

La API compone una respuesta con datos locales de inventario y autores obtenidos por HTTP. Consul anuncia las instancias y Stork selecciona una por turno. Compara la dirección que devuelve `/books/test` con el puerto al final de los nombres que devuelve una consulta real por ISBN.

## Estructura y dependencias

```text
app-books/
├── build.gradle.kts
├── README.md
├── sql/init-inventory.sql
└── src/main/
    ├── java/
    │   ├── com/programacion/distribuida/books/
    │   │   ├── BooksLifeCycle.java
    │   │   ├── clients/AuthorRestClient.java
    │   │   ├── config/RestClientConfig.java
    │   │   ├── db/Book.java
    │   │   ├── db/Inventory.java
    │   │   ├── dtos/{AuthorDto,BookDto}.java
    │   │   ├── repo/BookRepository.java
    │   │   ├── rest/{BookRest,PingRest}.java
    │   │   └── service/{BookService.java,impl/BookServiceImpl.java}
    │   └── org/example/Main.java
    └── resources/
        ├── application.properties
        └── META-INF/microprofile-config.properties
```

[build.gradle.kts](build.gradle.kts) declara el plugin Quarkus y su BOM, CDI (`quarkus-arc`), Jakarta REST (`quarkus-rest`), JSON-B (`quarkus-rest-jsonb`), Hibernate ORM, Panache y el driver JDBC de PostgreSQL. `quarkus-rest-client` y `quarkus-rest-client-jsonb` aportan el cliente HTTP y el mapeo JSON. `quarkus-smallrye-stork` integra el balanceo con el cliente REST, y `stork-service-discovery-consul` descubre instancias mediante Consul. La compilación usa UTF-8 y `-parameters`. Lombok genera getters, setters y métodos `toString()` de las entidades.

La clase `org.example.Main` es un ejemplo de consola del IDE; no inicia la API. Quarkus arranca mediante la tarea `quarkusDev` o el JAR empaquetado.

## Modelo y endpoints

| Clase | Función |
| --- | --- |
| [Book](src/main/java/com/programacion/distribuida/books/db/Book.java) | Mapea `books`: ISBN como ID `String`, título, precio `BigDecimal` y relación uno a uno con inventario. |
| [Inventory](src/main/java/com/programacion/distribuida/books/db/Inventory.java) | Mapea `inventory`: ISBN, unidades vendidas (`sold`) y suministradas (`supplied`). |
| [BookRepository](src/main/java/com/programacion/distribuida/books/repo/BookRepository.java) | Repositorio CDI transaccional que implementa `PanacheRepositoryBase<Book, String>`. |
| [AuthorRestClient](src/main/java/com/programacion/distribuida/books/clients/AuthorRestClient.java) | Cliente MicroProfile REST para `GET /authors/find/{isbn}` con URI base `stork://app-authors`. |
| [BookServiceImpl](src/main/java/com/programacion/distribuida/books/service/impl/BookServiceImpl.java) | Consulta el repositorio, construye el `BookDto` y agrega los autores al detalle del libro. |
| [BookRest](src/main/java/com/programacion/distribuida/books/rest/BookRest.java) | Construye las respuestas de listado, detalle y diagnóstico de Stork. |

`Inventory.bookIsbn` mapea `book_isbn`, que es clave primaria y referencia al libro. `@MapsId` hace que la asociación `Inventory.book` comparta ese identificador. En `Book`, `@OneToOne(mappedBy = "book")` declara el lado inverso de la asociación.

| Endpoint | Resultado |
| --- | --- |
| `GET /books` | Lista JSON con inventario y autores. Libros consulta `app-authors` una vez por cada ISBN. |
| `GET /books/{isbn}` | Devuelve el libro con su inventario y autores, o `404` si el ISBN no existe. |
| `GET /books/test` | Devuelve `Selected instance: <host>:<puerto>` sin enviar una petición HTTP a autores. |
| `GET /ping` | Devuelve `pong` para los chequeos de Consul, Caddy y Traefik. |

El listado devuelve `inventorySold` (unidades vendidas) e `inventorySupplied` (unidades suministradas). Cuando falta la fila de `inventory`, los dos campos valen `0`. Las existencias disponibles se calculan restando `inventorySold` de `inventorySupplied`. Con los datos de ejemplo, *Effective Java* tiene 50 unidades suministradas, 10 vendidas y 40 disponibles.

El detalle busca el ISBN en PostgreSQL antes de consultar autores. El listado y el detalle de un libro encontrado dependen de que responda la API de autores.

Para distinguir un libro sin inventario registrado de uno con cantidades en cero, consulta la fila por `book_isbn` en PostgreSQL. Usa las [consultas SQL de inventario](../docs/sql-inventario-libros.md#consultas-para-comprobar-la-carga). La API de libros ofrece consultas de lectura y la columna `version` existe en SQL sin un mapeo `@Version` en Java.

## Configuración

[application.properties](src/main/resources/application.properties) establece:

```properties
quarkus.http.port=8080
quarkus.http.host=0.0.0.0

quarkus.datasource.db-kind=postgresql
quarkus.datasource.jdbc.url=jdbc:postgresql://localhost:5434/books-db
quarkus.datasource.username=postgres
quarkus.datasource.password=postgres
quarkus.datasource.devservices.enabled=false

quarkus.hibernate-orm.schema-management.strategy=none
```

Dev Services está desactivado porque PostgreSQL se inicia explícitamente con Docker Compose. `app-books` usa el esquema que Flyway prepara al arrancar `app-authors`. En desarrollo, Hibernate puede informar diferencias del esquema mediante su comprobación en segundo plano. [Migraciones de la base compartida](../app-authors/README.md#migraciones-de-la-base-compartida)

Las credenciales son valores de práctica local. Para otra conexión se pueden usar `QUARKUS_DATASOURCE_JDBC_URL`, `QUARKUS_DATASOURCE_USERNAME` y `QUARKUS_DATASOURCE_PASSWORD`; esas variables tienen prioridad sobre el archivo.

## Balanceo con SmallRye Stork

El cliente REST usa `stork://app-authors` para enviar `GET /authors/find/{isbn}`. Stork descubre las instancias en Consul, configura un período de refresco de 5 segundos y aplica `round-robin`. La configuración activa está en [application.properties](src/main/resources/application.properties).

El registro de libros y el descubrimiento de autores usan `consul.host` y `consul.port`. En Stork, esos valores se pasan mediante `service-discovery.consul-host` y `service-discovery.consul-port`.

Al iniciar una tercera instancia en `8072`, Consul puede incorporarla al descubrimiento una vez registrada y con el chequeo pasando. Consulta `/books/test` varias veces para observar la selección sin enviarle una petición HTTP a autores. Los endpoints de listado y detalle sí llaman a autores. [Probar el tráfico por Caddy o Traefik](../deployment/README.md)

El bloque `customers-api` de este módulo queda reservado para un posible cliente de la API de clientes. En la práctica actual, `app-customers` usa Quarkus y llama a `app-books` para completar los pedidos. [Guía de clientes](../app-customers/README.md)

## Registro en Consul

`BooksLifeCycle` registra `app-books-<hostname>:<puerto>` y configura un chequeo HTTP a `http://<hostname>:<puerto>/ping` cada 10 segundos. `GET /ping` devuelve `pong`. Al detener Quarkus, el ciclo de vida intenta retirar la instancia. Consul debe poder resolver el hostname y acceder al puerto anunciado. [Código del ciclo de vida](src/main/java/com/programacion/distribuida/books/BooksLifeCycle.java)

El agente se ejecuta por separado del Compose de PostgreSQL y Adminer. El registro usa `127.0.0.1:8500` por defecto y admite `CONSUL_HOST` y `CONSUL_PORT`. Verifica el estado HTTP y el registro con estas consultas.

```bash
curl -fsS http://localhost:8080/ping
curl -fsS http://localhost:8500/v1/health/checks/app-books
curl -fsS 'http://localhost:8500/v1/health/node/<nombre-del-nodo>'
```

Sustituye `<nombre-del-nodo>` por el nombre que aparece en Consul antes de ejecutar la tercera consulta. **Service health** refleja los chequeos de la instancia. **Node health** refleja los chequeos del nodo de Consul.

## Arranque paso a paso

Ejecutar los comandos desde la raíz del repositorio `Programacion-Distribuida`.

1. Seleccionar un JDK 25 completo y comprobar las versiones de la terminal.

   ```bash
   java -version
   javac -version
   ```

   [Configurar el JDK 25](../README.md#preparar-el-jdk-y-el-directorio-de-trabajo) si falta `javac` o aparece `JAVA_COMPILER`.

2. Levantar PostgreSQL y Adminer:

   ```bash
   docker compose -f app-authors/docker-compose.yml up -d
   docker compose -f app-authors/docker-compose.yml ps
   docker compose -f app-authors/docker-compose.yml exec -T authors pg_isready -U postgres -d books-db
   ```

   Esperar a que PostgreSQL acepte conexiones. Se usa `5434` en el equipo para evitar el `5433` de la práctica `web03`. Adminer se publica en `http://localhost:9091`; su puerto interno 8080 no ocupa el puerto HTTP de libros.

3. [Iniciar Consul](../README.md#iniciar-consul) en el puerto `8500`. Ejecutar `bash gradlew :app-authors:quarkusBuild --configure-on-demand` para generar `app-authors/build/quarkus-app/`. Arrancar la primera instancia en `8070` y la segunda en `8071`, cada una en su propia terminal. [Comandos para ejecutar el JAR](../app-authors/README.md#empaquetar-y-ejecutar-fuera-del-modo-de-desarrollo)

   Flyway prepara la base compartida en el primer arranque y aplica las migraciones pendientes en los siguientes. Si la base tiene tablas creadas manualmente y carece de historial, seguir el flujo de baseline antes de iniciar ambas instancias. [Base inicializada manualmente](../app-authors/README.md#base-inicializada-manualmente)

4. Cuando las dos instancias de autores respondan, iniciar libros en otra terminal con el mismo JDK.

   ```bash
   bash gradlew :app-books:quarkusDev --configure-on-demand -Ddebug=false --console=plain
   ```

   `-Ddebug=false` desactiva el puerto de depuración `5005`. La API de libros escucha en `8080`.

5. Ejecutar las consultas de prueba desde otra terminal. [Probar la selección y el tráfico](#probar-la-selección-y-el-tráfico)

6. Detener cada proceso con `Ctrl+C`. Detener los contenedores cuando las aplicaciones hayan dejado de usar la base.

   ```bash
   docker compose -f app-authors/docker-compose.yml stop
   ```

El Compose actual no declara un volumen con nombre. Conservar los contenedores y respaldar los datos antes de eliminarlos o recrearlos.

## Probar la selección y el tráfico

1. Comprobar la selección con cuatro peticiones seguidas a `app-books`.

   ```bash
   for intento in 1 2 3 4; do
     curl -fsS -w '\n' http://localhost:8080/books/test
   done
   ```

   Con ambas instancias disponibles, las respuestas deben alternar entre `8070` y `8071`. El primer puerto depende del orden de descubrimiento y de las solicitudes previas.

2. Repetir la consulta por ISBN para probar el envío de tráfico. Cada petición a `app-books` llama por HTTP a `/authors/find/978-0134686097` en la instancia elegida.

   ```bash
   curl -fsS -w '\n' http://localhost:8080/books/978-0134686097
   ```

   El nombre de cada autor termina con el puerto de la instancia que atendió la llamada. El sufijo pertenece a la respuesta de `app-authors`. [Comportamiento de app-authors](../app-authors/README.md#api-y-persistencia-de-autores)

3. Comprobar el listado y un ISBN que no existe.

   ```bash
   curl -i http://localhost:8080/books
   curl -i http://localhost:8080/books/isbn-inexistente
   ```

   Con la carga de ejemplo, el listado devuelve cinco libros y realiza cinco llamadas a autores. Las llamadas consecutivas pueden llegar a distintas réplicas. El ISBN inexistente devuelve `404` antes de llamar a autores.

## Compilar y empaquetar

Para usar los JAR en la práctica integrada, inicia PostgreSQL y Consul como se indica arriba. Si estás usando `quarkusDev`, detenlo antes de ocupar los mismos puertos. Compila los dos servicios desde la raíz.

```bash
bash gradlew :app-authors:quarkusBuild :app-books:quarkusBuild --configure-on-demand
```

Con PostgreSQL disponible, ejecutar primero el JAR de autores para aplicar las migraciones pendientes:

```bash
java -jar app-authors/build/quarkus-app/quarkus-run.jar
```

Con la primera instancia lista, iniciar la segunda en otra terminal.

```bash
java -Dquarkus.http.port=8071 -jar app-authors/build/quarkus-app/quarkus-run.jar
```

Cuando ambas instancias respondan, iniciar el JAR de libros en otra terminal.

```bash
java -jar app-books/build/quarkus-app/quarkus-run.jar
```

Para probar el balanceo desde clientes, añade la [segunda instancia de libros en 8081](../README.md#iniciar-clientes-y-la-segunda-instancia-de-libros). El comando de compilación genera un JAR que puedes reutilizar en ambos puertos.

Para distribuir cada servicio, copiar su carpeta `build/quarkus-app/` completa con el JAR y sus dependencias. Configurar la conexión a PostgreSQL y la conexión a Consul según el entorno de despliegue.

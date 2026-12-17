# app-customers

Microservicio de consulta de clientes y pedidos con Java 25, Quarkus 4.0.2 y Gradle 9.8.2 con Kotlin DSL. El módulo incluye su propio Gradle Wrapper.

## Qué resuelve en Programación Distribuida

El cliente de la API puede consultar un pedido completo sin conocer las direcciones de libros ni de autores. El servicio obtiene los pedidos en PostgreSQL y resuelve los ISBN por REST. Compara un cliente con pedidos y otro sin ellos para identificar cuándo se necesita una llamada remota.

## Preparar la base

Desde la raíz del proyecto de clase, inicia la base y comprueba que acepta conexiones.

```bash
docker compose -f app-authors/docker-compose.yml up -d
docker compose -f app-authors/docker-compose.yml exec -T authors pg_isready -U postgres -d books-db
```

El servicio usa PostgreSQL en `localhost:5434/books-db`. Adminer permite consultar esa base en [localhost:9091](http://localhost:9091). En el entorno de clase, el usuario y la contraseña de desarrollo son `postgres`.

1. Si partes de una base vacía, inicia primero Consul y `app-authors` según [los pasos de ejecución](#ejecutar-con-los-servicios-de-clase). Comprueba que las migraciones de `app-authors` ya crearon `authors`, `books`, `books_authors` e `inventory`.
2. Si faltan las tres tablas `customer`, `purchaseorder` y `lineitem`, ejecuta [sql/customers.sql](sql/customers.sql) una vez en la opción **Comando SQL** de Adminer. El script usa los ISBN de *Effective Java* y *Head First Java* del ejemplo de clase.
3. Si las tablas ya existen, omite el script. Hibernate conserva el esquema y los datos. Los ejemplos de abajo usan los identificadores del script.

## Compilar el módulo

Usa un JDK 25 con `javac`. Desde la carpeta `app-customers`, ejecuta lo siguiente. La primera compilación necesita conexión a internet para descargar las dependencias. Las pruebas unitarias funcionan sin servidores activos.

```bash
./gradlew build
```

## Ejecutar con los servicios de clase

Si el agente de Consul todavía está apagado, ejecuta `./consul agent -dev` desde la carpeta del ejecutable y deja abierta esa terminal. Comprueba su estado con `curl http://127.0.0.1:8500/v1/status/leader`. El puerto se puede cambiar con `CONSUL_PORT`, por ejemplo `export CONSUL_PORT=5800` en cada terminal si el agente escucha allí.

En el proyecto de clase, desde la raíz `Programacion-Distribuida`, compila los servicios que proporcionan libros y autores.

```bash
bash gradlew :app-authors:quarkusBuild :app-books:quarkusBuild --configure-on-demand
```

Ejecuta cada comando en una terminal distinta desde esa misma raíz. Omite las instancias que ya estén activas. Para observar el balanceo, deja activas las dos instancias de libros. Con una sola también se pueden consultar los pedidos.

```bash
java -jar app-authors/build/quarkus-app/quarkus-run.jar
java -Dquarkus.http.port=8080 -Dquarkus.http.access-log.enabled=true -jar app-books/build/quarkus-app/quarkus-run.jar
java -Dquarkus.http.port=8081 -Dquarkus.http.access-log.enabled=true -jar app-books/build/quarkus-app/quarkus-run.jar
```

Con las tres tablas de clientes preparadas y el módulo compilado, abre otra terminal en la carpeta `app-customers` e inicia el servicio.

```bash
java -jar build/quarkus-app/quarkus-run.jar
```

Con el ZIP extraído puedes iniciar este módulo del mismo modo. Los servicios de autores y libros se ejecutan por separado. En modo de desarrollo también puedes usar `./gradlew quarkusDev`.

## Comprobar la API

Espera unos segundos para que Consul verifique las instancias. Ejecuta estas consultas en otra terminal.

```bash
curl -sS http://localhost:8090/ping
curl -sS http://localhost:8090/customers
curl -sS http://localhost:8090/customers/1
curl -sS http://localhost:8090/customers/2
curl -i http://localhost:8090/customers/999
```

| Consulta | Resultado con los datos de ejemplo |
| --- | --- |
| `/ping` | Devuelve `pong`. Consul comprueba esta ruta cada cinco segundos. |
| `/customers` | Lista a Ana Pérez y Luis Torres con su identificador y correo. |
| `/customers/1` | Muestra el pedido 101, total 130, dos ejemplares de *Effective Java* y uno de *Head First Java*. |
| `/customers/2` | Devuelve el cliente con `"orders":[]`. |
| `/customers/999` | Devuelve HTTP 404 porque el cliente no existe. |

## Verificar Consul y Stork

```bash
curl -sS 'http://127.0.0.1:8500/v1/health/service/app-customers?passing=true'
curl -sS 'http://127.0.0.1:8500/v1/health/service/app-books?passing=true'
for i in 1 2 3 4; do curl -sS http://localhost:8090/customers/test; echo; done
```

La primera consulta debe incluir el puerto 8090. La segunda debe incluir 8080 y 8081. Con ambas instancias sanas, la ruta de diagnóstico muestra por turnos qué instancia elige Stork. Para comprobar tráfico real, vuelve a consultar `/customers/1` y busca `GET /books/` en las dos terminales de libros. El puerto que acompaña al nombre del autor identifica a `app-authors`.

Si usas los proxies de la práctica, compara las mismas consultas con prefijo. Ambos deben devolver el pedido 101 con los datos de ejemplo.

```bash
curl -fsS -w '\n' http://127.0.0.1:9090/app-customers/customers/1
curl -fsS -w '\n' http://127.0.0.1:7070/app-customers/customers/1
```

Detén `app-customers` con Ctrl+C. Repite la consulta de Consul para comprobar que el servicio se retiró. Si era la única instancia, el resultado será `[]`.

## Configuración y flujo de datos

[application.properties](src/main/resources/application.properties) define los valores locales. Puedes cambiar la conexión con `CUSTOMERS_DB_URL`, `CUSTOMERS_DB_USERNAME` y `CUSTOMERS_DB_PASSWORD`. Para otra instancia usa `QUARKUS_HTTP_PORT`. Configura `CONSUL_HOST` y `CONSUL_PORT` para localizar el agente y `CUSTOMERS_ADDRESS` para indicar la dirección donde el agente puede comprobar el servicio.

Los repositorios Panache consultan clientes, pedidos y líneas. Para cada ISBN distinto del pedido, el cliente REST llama a `GET /books/{isbn}` mediante `stork://app-books`. Stork descubre las instancias en Consul y aplica `round-robin`. Si el detalle falla, comprueba primero `app-books` y `app-authors`. La lista de clientes y las consultas de clientes sin pedidos solo requieren la base de datos una vez iniciado el servicio.

En el ejemplo de clase, el bloque `customers-api` de `app-books` apunta a `app-customers`. La consulta de pedidos usa el sentido contrario y se implementa completamente en este módulo.

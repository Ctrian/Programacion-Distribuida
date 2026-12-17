# Programación Distribuida

Las tres primeras prácticas presentan el modelo cliente-servidor, el despliegue y la persistencia. Las tres siguientes conectan servicios Quarkus para consultar los pedidos de un cliente, sus libros y los autores. Cada guía incluye cómo ejecutar la práctica y qué resultado comprobar.

| Práctica | Problema de Programación Distribuida | Prueba |
| --- | --- | --- |
| [1. web01](web01/README.md#compilación-y-despliegue) | Desplegar una API en un servidor externo. | Distinguir la página estática del saludo REST dentro del WAR. |
| [2. web02](web02/README.md#ejecución-con-gradle) | Ofrecer el mismo contrato HTTP desde un proceso autónomo. | Cambiar el nombre en `/api/hola/Ana` y observar la respuesta. |
| [3. web03](web03/README.md#preparar-postgresql) | Consultar por JDBC una base en otro proceso. | Comparar `/books` con las filas de PostgreSQL. |
| [4. app-authors](app-authors/README.md#puertos-y-arranque-paso-a-paso) | Compartir un esquema versionado y registrar réplicas. | Localizar dos instancias sanas en Consul. |
| [5. app-books](app-books/README.md#arranque-paso-a-paso) | Encontrar autores por nombre de servicio y repartir llamadas REST. | Comparar `/books/test` con la respuesta por ISBN. |
| [6. app-customers](app-customers/README.md) | Combinar pedidos locales con información de otros servicios. | Consultar `/customers/1` y localizar las llamadas en las dos réplicas de libros. |
| [Caddy y Traefik](deployment/README.md) | Dar al navegador una entrada común a varias APIs. | Comparar la misma consulta por ambos proxies y detener una réplica. |

## Recorrido de un pedido

Al pedir `/app-customers/customers/1`, el navegador usa **uno** de los dos proxies. El proxy elimina el prefijo y entrega `/customers/1` a clientes. Para cada ISBN distinto, el cliente REST consulta una instancia de libros, que a su vez solicita los autores.

```text
                  Navegador
                      │
           ┌──────────┴──────────┐
           ▼                     ▼
      Caddy :9090          Traefik :7070
           │                     │
           └──────────┬──────────┘
                      ▼
             app-customers :8090
                      │
                 REST + Stork
           ┌──────────┴──────────┐
           ▼                     ▼
     app-books :8080       app-books :8081
           └──────────┬──────────┘
                      │
                 REST + Stork
           ┌──────────┴──────────┐
           ▼                     ▼
    app-authors :8070     app-authors :8071

    Consul :8500       Registro y descubrimiento
    PostgreSQL :5434   Base compartida books-db
    Adminer :9091      Consulta de la base
```

Las ramas muestran las réplicas disponibles. Stork elige una por llamada. Los puertos de PostgreSQL y Adminer son los publicados en Ubuntu. [Estado de los módulos](#estado-del-proyecto)

## Ejecutar desde la terminal de Ubuntu

Puedes compilar y ejecutar el proyecto desde Bash sin abrir IntelliJ IDEA. Para las prácticas de autores, libros y clientes necesitarás un JDK 25 completo, Docker con Compose y el binario de Consul. Mantén Consul y cada aplicación en una terminal distinta para ver sus registros y detenerlos por separado.

### Preparar el JDK y el directorio de trabajo

Para los comandos de Gradle, Java y Docker Compose, sitúate en `Programacion-Distribuida`, donde está `gradlew`. Si estás en `app-authors` o en otro módulo directamente debajo de la raíz, vuelve con `cd ..`.

Puedes reutilizar un JDK descargado por IntelliJ sin abrir el IDE. Usa `ls ~/.jdks` para ver los que tienes y ajusta la ruta del ejemplo a tu instalación. Si instalaste el JDK 25 por otro medio, usa su directorio en `JAVA_HOME`.

```bash
export JAVA_HOME="$HOME/.jdks/jbr-25.0.5.1"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
javac -version
```

Ambos comandos deben mostrar la versión 25. Los `export` se aplican a la terminal actual. Repite la configuración en cada terminal nueva donde vayas a usar Gradle o Java si el JDK 25 aún no está seleccionado.

Si aparece `configuring project ':web03'` al compilar libros, Gradle está evaluando la configuración del proyecto multimódulo. El servidor de `web03` sigue apagado salvo que lo hayas iniciado por separado. Si el error menciona `JAVA_COMPILER`, comprueba que `"$JAVA_HOME/bin/javac" -version` muestre Java 25. La opción `--configure-on-demand` limita los proyectos que Gradle configura para la tarea solicitada. El compilador sigue siendo necesario.

### Iniciar Consul

Abre una terminal en la carpeta donde está el ejecutable `consul` y ejecuta el agente en modo de desarrollo para la práctica local. Déjalo abierto mientras uses los servicios.

```bash
./consul agent -dev
```

Desde otra terminal, comprueba que el agente responda en el puerto `8500`. La respuesta debe contener la dirección del líder.

```bash
curl -fsS http://localhost:8500/v1/status/leader
```

### Levantar PostgreSQL y Adminer

Desde la raíz del repositorio, indica la ruta del Compose de `app-authors` y espera a que `pg_isready` confirme que PostgreSQL acepta conexiones.

```bash
docker compose -f app-authors/docker-compose.yml up -d
docker compose -f app-authors/docker-compose.yml ps
docker compose -f app-authors/docker-compose.yml exec -T authors pg_isready -U postgres -d books-db
```

`docker ps` muestra todos los contenedores activos. El comando `ps` de Compose filtra los de esta práctica. Si abres la terminal dentro de `app-authors`, puedes usar `docker compose up -d`. El servicio `authors` de este Compose es el contenedor de PostgreSQL. El servidor Java se inicia en el paso siguiente.

### Iniciar los servicios de autores y libros

Si la base tiene tablas creadas manualmente y carece de historial de Flyway, sigue el flujo de baseline antes de iniciar autores. [Base inicializada manualmente](app-authors/README.md#base-inicializada-manualmente)

Desde la raíz, compila autores y libros juntos. Repite este paso cuando cambies el código. `quarkusBuild` genera los archivos de cada servicio. Los comandos `java -jar` que siguen inician los servidores.

```bash
bash gradlew :app-authors:quarkusBuild :app-books:quarkusBuild --configure-on-demand
```

Inicia la primera instancia en `8070`. Si ya está en ejecución y responde en ese puerto, puedes usarla.

```bash
java -jar app-authors/build/quarkus-app/quarkus-run.jar
```

Cuando la primera instancia responda a `curl -fsS http://localhost:8070/ping`, inicia la segunda en otra terminal para probar el balanceo. Puedes reutilizar el mismo JAR para una tercera instancia con `-Dquarkus.http.port=8072`.

```bash
java -Dquarkus.http.port=8071 -jar app-authors/build/quarkus-app/quarkus-run.jar
```

Comprueba que Consul devuelva las dos instancias sanas.

```bash
curl -fsS 'http://localhost:8500/v1/health/service/app-authors?passing=true'
```

Inicia libros en otra terminal. El registro HTTP permite comprobar qué peticiones recibe esta instancia.

```bash
java -Dquarkus.http.port=8080 -Dquarkus.http.access-log.enabled=true -jar app-books/build/quarkus-app/quarkus-run.jar
```

Para trabajar con recarga automática en el mismo puerto, puedes sustituir el comando anterior por `bash gradlew :app-books:quarkusDev --configure-on-demand -Ddebug=false --console=plain`.

Repite la consulta a `/books/test` para ver cómo se alternan las instancias elegidas. La consulta por ISBN prueba la llamada HTTP de libros a autores. [Pruebas de selección y tráfico](app-books/README.md#probar-la-selección-y-el-tráfico)

```bash
curl -fsS -w '\n' http://localhost:8080/books/test
curl -fsS -w '\n' http://localhost:8080/books/978-0134686097
```

### Iniciar clientes y la segunda instancia de libros

Para observar cómo clientes reparte las consultas de libros, deja activa la instancia de `8080` e inicia otra en una terminal nueva.

```bash
java -Dquarkus.http.port=8081 -Dquarkus.http.access-log.enabled=true -jar app-books/build/quarkus-app/quarkus-run.jar
```

En una base nueva, espera a que autores aplique las migraciones y sigue la [preparación de clientes](app-customers/README.md#preparar-la-base). Si ya existen `customer`, `purchaseorder` y `lineitem`, omite el script de ejemplo.

Desde la raíz, en otra terminal, usa el wrapper propio de clientes para compilar con Quarkus 4.0.2 y arrancar en `8090`.

```bash
(cd app-customers && bash gradlew build) &&
  java -jar app-customers/build/quarkus-app/quarkus-run.jar
```

Espera a que Consul muestre las instancias sanas. En una terminal libre, compara la selección de Stork con una petición real.

```bash
curl -fsS -w '\n' http://127.0.0.1:8090/ping
for intento in 1 2 3 4; do
  curl -fsS -w '\n' http://127.0.0.1:8090/customers/test
done
curl -fsS -w '\n' http://127.0.0.1:8090/customers/1
```

Con dos réplicas sanas y sin tráfico adicional, la prueba alterna `8080` y `8081`. Con los datos de ejemplo, el pedido 101 incluye dos ISBN distintos. Busca `GET /books/` en ambas terminales para confirmar las llamadas.

### Probar los proxies de la práctica

Con las APIs activas, elige una forma de arrancar los proxies. La [guía de Docker Compose](deployment/README.md#levantar-los-proxies-con-docker-compose) permite ejecutar Caddy y Traefik juntos en Ubuntu. También puedes [instalar los binarios](deployment/README.md#instalar-caddy-y-traefik-en-ubuntu) y [ejecutarlos en dos terminales](deployment/README.md#arrancar-los-procesos). Prueba el pedido por [Caddy](http://127.0.0.1:9090/app-customers/customers/1) y por [Traefik](http://127.0.0.1:7070/app-customers/customers/1).

El navegador usa una sola dirección de entrada, Caddy en `9090` o Traefik en `7070`. El proxy decide a qué servicio enviar cada ruta. El cliente puede seguir usando la misma URL aunque cambien los puertos de las réplicas detrás del proxy.

**¿Quién elige la réplica de autores?** Depende de quién hace la consulta.

```text
Navegador → Caddy o Traefik
            ├── /app-authors/authors/1
            │   └── El proxy elige → app-authors :8070 o :8071
            │
            └── /app-books/books/978-0134686097
                └── app-books :8080
                    └── Stork elige → app-authors :8070 o :8071
                         ↑
                         Consul entrega las instancias sanas
```

Son las mismas dos réplicas de autores. En la segunda ruta el proxy tiene un único destino para libros. La elección entre `8070` y `8071` ocurre dentro de `app-books`, al pedir los autores del libro.

| Componente | Qué hace en esta práctica |
| --- | --- |
| Caddy o Traefik | Recibe la petición del navegador, quita el prefijo y elige un destino disponible de su lista. |
| Consul | Registra las instancias y comprueba su estado mediante `/ping`. |
| Stork | Consulta Consul y elige por turnos una réplica de libros para clientes o de autores para libros. |
| Cliente REST de clientes | Envía `GET /books/{isbn}` a la instancia de libros seleccionada. |
| Cliente REST de libros | Envía `GET /authors/find/{isbn}` a la instancia que seleccionó Stork. |

La [guía de Caddy y Traefik](deployment/README.md) muestra cómo iniciar los proxies, ver el panel de Traefik y [probar qué ocurre cuando se detiene una réplica](deployment/README.md#qué-pasa-si-se-detiene-una-réplica).

### Revisar y detener procesos

Desde la raíz, detén los proxies con `docker compose -f deployment/docker-compose.yml down` si seguiste la guía de Docker o con `Ctrl+C` si usaste los binarios. Detén las aplicaciones Java con `Ctrl+C` y deja Consul para el final para que las APIs puedan retirar su registro. Cuando las aplicaciones hayan dejado de usar PostgreSQL, ejecuta `docker compose -f app-authors/docker-compose.yml stop` desde la raíz para pausar la práctica y conservar los contenedores. Haz un respaldo de los datos que quieras conservar antes de quitar los contenedores con `down`, ya que el Compose no declara un volumen con nombre para la base.

| Comando o atajo | Para qué sirve |
| --- | --- |
| `docker ps` / `docker ps -a` | Lista los contenedores activos o todos, incluidos los detenidos. |
| `docker stop <nombre>` | Detiene el contenedor cuyo nombre indiques. |
| `docker compose -f app-authors/docker-compose.yml down` | Detiene y elimina los contenedores y las redes de ese Compose. Dentro de `app-authors`, equivale a `docker compose down`. |
| `ps aux \| grep -i java` | Busca procesos Java y muestra su PID. |
| `kill <PID>` | Envía una señal de terminación al proceso indicado. Comprueba el PID antes de usarlo. |
| `ss -tulpn` | Muestra los puertos TCP y UDP en escucha y, cuando tienes permisos, los procesos asociados. |
| `Ctrl+L` | Limpia la pantalla de Bash. |

## Práctica 1: web01 — REST y despliegue WAR

Aplicación Java que expone un saludo por HTTP mediante Jakarta REST y se empaqueta con Gradle como WAR para desplegarse en un servidor externo.

- Página estática en la raíz de la aplicación.
- Recurso `GET /api/hola/{name}`: devuelve un saludo con la fecha y hora del servidor.
- Separación entre código de aplicación y entorno de ejecución; introducción al modelo cliente-servidor.

Consultar [la documentación de web01](web01/README.md) para compilar, desplegar, comprobar las rutas y entender los requisitos de compatibilidad REST del servidor.

## Práctica 2: web02 — RESTEasy y Undertow embebido

La aplicación inicia su servidor HTTP desde `Web02Main`, sin desplegar un WAR en un servidor externo. RESTEasy implementa Jakarta REST y Undertow atiende las conexiones HTTP. El recurso `GET /api/hola/{name}` devuelve un saludo y la fecha y hora del servidor.

Consultar [la documentación de web02](web02/README.md) para entender la arquitectura, configurar el JDK y ejecutar la aplicación desde IntelliJ, Gradle o el lanzador generado. Esta práctica introduce el control del ciclo de vida de un servicio autónomo como base de programación distribuida.

## Compilar y ejecutar

Ejecutar los comandos desde la raíz del repositorio con un **JDK 25 completo**. Comprobar que `java -version` y `javac -version` correspondan al mismo JDK. El wrapper usa Gradle `9.8.2`.

```bash
bash gradlew :web01:war --configure-on-demand
```

El resultado es `web01/build/libs/web01-1.0-SNAPSHOT.war`. El WAR no incorpora una implementación Jakarta REST; el servidor debe proporcionarla. Los fuentes y el wrapper se versionan; los archivos generados en `build/` no se incluyen.

Para iniciar `web02` mediante Gradle:

```bash
bash gradlew :web02:run --configure-on-demand
```

O generar su distribución y ejecutar el lanzador con sus dependencias:

```bash
bash gradlew :web02:installDist --configure-on-demand
./web02/build/install/web02/bin/web02
```

Comprobar desde otra terminal:

```bash
curl -i http://localhost:8080/api/hola/Ana
```

Se espera estado `200` y el texto `hola Ana - ...`. `web01`, `web02`, `web03` y `app-books` usan el puerto 8080 en las configuraciones de ejemplo. Ejecutarlos por separado o asignarles puertos distintos. Detener `web02` con `Ctrl+C` si se arrancó desde terminal.

## Práctica 3: web03 — Helidon y PostgreSQL

API de libros con Helidon SE, respuesta JSON y acceso JDBC a PostgreSQL.
Su Compose inicia PostgreSQL para `web03-db` en el puerto 5433 y Adminer en 9090. Para una base nueva, la guía incluye el SQL de demostración.

Consultar [la documentación de web03](web03/README.md).


## Práctica 4: app-authors — Quarkus

Servicio con Quarkus, CDI, Jakarta REST, JSON-B y persistencia con Panache. Expone `GET /authors`, `GET /authors/{id}` y `GET /authors/find/{isbn}` para consultar autores. Conserva `GET /config` como ejemplo de MicroProfile Config: devuelve un cuerpo vacío y escribe los valores en consola.

`app-authors` aplica con Flyway las migraciones de la base compartida al arrancar. También registra su instancia en Consul con un chequeo HTTP a `/ping`. [Migraciones](app-authors/README.md#migraciones-de-la-base-compartida) · [Registro en Consul](app-authors/README.md#registro-en-consul)

## Práctica 5: app-books — libros e inventario con Quarkus

API de consulta de libros e inventario con Java 25, Jakarta REST, JSON-B y Panache. `GET /books` y `GET /books/{isbn}` incluyen los autores de cada libro. El cliente REST pide los autores a una instancia de `app-authors` que SmallRye Stork descubre en Consul y elige por turnos. `GET /books/test` muestra la dirección elegida sin llamar a `app-authors`. [Guía de app-books](app-books/README.md)

`app-books` también se registra en Consul con un chequeo HTTP a `/ping`. [Configuración de Stork](app-books/README.md#balanceo-con-smallrye-stork) · [Registro de libros en Consul](app-books/README.md#registro-en-consul)

### Arrancar autores y libros

El flujo de terminal incluye la preparación del JDK, el arranque de Consul y PostgreSQL, y las comprobaciones de ambas APIs. [Ejecutar desde la terminal de Ubuntu](#ejecutar-desde-la-terminal-de-ubuntu)

| Proceso | Puerto en el equipo |
| --- | ---: |
| API de autores, primera y segunda instancia | 8070 y 8071 |
| API de libros, primera y segunda instancia | 8080 y 8081 |
| Caddy, Traefik y panel de Traefik | 9090, 7070 y 8888 |
| Servidor de clientes | 8090 |
| PostgreSQL compartido (`books-db`) | 5434 |
| Adminer de la práctica | 9091 |
| Consul, para registro y descubrimiento | 8500 |

Con `quarkus.flyway.migrate-at-start=true` y `quarkus.flyway.baseline-on-migrate=false`, Flyway crea las tablas y carga los datos de ejemplo en una base vacía. En una base con historial, aplica las versiones pendientes. Por ejemplo, si ya figura `1.0.3` en el historial y se añade una migración `1.0.4`, el arranque normal aplica `1.0.4` una sola vez. El baseline automático se activa para el primer arranque de una base preparada manualmente y sin historial, con la versión de partida indicada explícitamente. [Flujo de Flyway](app-authors/README.md#migraciones-de-la-base-compartida) · [SQL de autores y libros](docs/sql-autores-libros.md) · [SQL de inventario](docs/sql-inventario-libros.md)

> **Segunda instancia de `app-authors` en IntelliJ IDEA**
>
> 1. Abrir **Run → Edit Configurations…**, duplicar la configuración Gradle de `:app-authors:quarkusDev` y nombrar la copia `app-authors 8071`.
> 2. Pegar esta línea en el campo **Run** o **Tasks and Arguments**.
>
>    ```text
>    :app-authors:quarkusDev --jvm-args=-Dquarkus.http.port=8071 -Ddebug=false
>    ```
>
> 3. Guardar con **Apply → OK**, iniciar la copia con **Run** y comprobar que responde en `http://localhost:8071/authors/1` mientras la primera instancia sigue en `8070`.
>
> `--jvm-args` pasa el puerto HTTP a la JVM de Quarkus. `-Ddebug=false` evita que la segunda instancia intente usar el puerto de depuración predeterminado `5005`. Para depurar la segunda instancia, usar `-Ddebug=5006` en su lugar.

## Práctica 6: app-customers — pedidos con Quarkus y Stork

`GET /customers` lista clientes. `GET /customers/{id}` combina los pedidos y sus líneas con los datos de libros y autores obtenidos por REST. Comprueba la salud en `/ping` y la selección de libros en `/customers/test`. [Guía de app-customers](app-customers/README.md)

## Estado del proyecto

| Módulo | Estado actual |
| --- | --- |
| [web01](web01/README.md) | WAR con página estática y saludo Jakarta REST. El endpoint requiere un servidor externo que proporcione una implementación compatible. |
| [web02](web02/README.md) | Servicio autónomo con RESTEasy y Undertow. Expone el saludo en `GET /api/hola/{name}` y se ejecuta con Gradle o el lanzador de la distribución. |
| [web03](web03/README.md) | API Helidon SE de solo lectura. `GET /books` devuelve JSON desde su propia base `web03-db`, cuya tabla de demostración se prepara manualmente. |
| [app-authors](app-authors/README.md) | API de autores. Administra el esquema compartido con Flyway hasta `1.0.3`. Para la práctica se ejecutan dos instancias en `8070` y `8071`. |
| [app-books](app-books/README.md) | API de libros e inventario. Usa Stork con Consul y `round-robin` para llamar a autores. `/books/test` muestra la instancia seleccionada. |
| [app-customers](app-customers/README.md) | Quarkus 4.0.2, Panache y cliente REST con Stork. Consulta clientes, pedidos y libros en `8090`. |

En una prueba previa sobre PostgreSQL 18.6, las tres migraciones reprodujeron el esquema y los datos de los scripts manuales en una base temporal. También se verificó el arranque de `app-authors` sobre una base existente con baseline `1.0.3` y la respuesta HTTP 200 de `GET /authors`.

## Organización del repositorio

La rama única es `main`. Integra los seis módulos y conserva el historial de las antiguas ramas `main` y `master` mediante un commit de fusión.

La documentación original de `master` conserva el contexto de publicación de las primeras prácticas. Para la estructura y los comandos actuales, usar este README y los de cada módulo. [Archivo histórico](docs/historial/README-master.md)

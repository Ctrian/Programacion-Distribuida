# Programación Distribuida

Proyecto Gradle con seis módulos. `web01`, `web02` y `web03` se ejecutan de forma independiente. `app-authors` y `app-books` forman el ejemplo integrado de servicios Quarkus con PostgreSQL compartido. `app-customers` introduce Spring Boot y el registro automático en Consul. [Estado de los módulos](#estado-del-proyecto)

## Ejecutar desde la terminal de Ubuntu

Puedes compilar y ejecutar el proyecto desde Bash sin abrir IntelliJ IDEA. Para la práctica de autores y libros necesitarás un JDK 25 completo, Docker con Compose y el binario de Consul. Mantén Consul y cada aplicación en una terminal distinta para ver sus registros y detenerlos por separado.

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

Si abres la terminal dentro de `app-authors`, puedes usar `docker compose up -d`. El servicio `authors` de este Compose es el contenedor de PostgreSQL. El servidor Java se inicia en el paso siguiente.

### Iniciar los servicios de autores y libros

Si la base tiene tablas creadas manualmente y carece de historial de Flyway, sigue el flujo de baseline antes de iniciar autores. [Base inicializada manualmente](app-authors/README.md#base-inicializada-manualmente)

Empaqueta `app-authors` desde la raíz. Repite `quarkusBuild` cuando cambies el código y quieras actualizar el JAR.

```bash
bash gradlew :app-authors:quarkusBuild
```

Para seleccionar el JDK solo durante la compilación, puedes ejecutar `JAVA_HOME="$HOME/.jdks/jbr-25.0.5.1" bash gradlew :app-authors:quarkusBuild`.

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

Inicia `app-books` en otra terminal. Libros escucha en `8080` y `-Ddebug=false` desactiva el puerto de depuración de Quarkus para esa ejecución.

```bash
bash gradlew :app-books:quarkusDev -Ddebug=false --console=plain
```

Repite la consulta a `/books/test` para ver cómo se alternan las instancias elegidas. La consulta por ISBN prueba la llamada HTTP de libros a autores. [Pruebas de selección y tráfico](app-books/README.md#probar-la-selección-y-el-tráfico)

```bash
curl -fsS -w '\n' http://localhost:8080/books/test
curl -fsS -w '\n' http://localhost:8080/books/978-0134686097
```

### Probar los proxies de la práctica

Con las APIs en ejecución, puedes acceder a ellas por Caddy en `9090` o por Traefik en `7070`. La guía muestra cómo arrancar ambos en Linux, seguir las rutas en el panel de Traefik y distinguir el balanceo del proxy de la selección de Stork. [Práctica de Caddy y Traefik](deployment/README.md)

### Revisar y detener procesos

Usa `Ctrl+C` en la terminal de cada aplicación y del agente Consul. Cuando las aplicaciones hayan dejado de usar PostgreSQL, ejecuta `docker compose -f app-authors/docker-compose.yml stop` desde la raíz para pausar la práctica y conservar los contenedores. Haz un respaldo de los datos que quieras conservar antes de quitar los contenedores con `down`, ya que el Compose no declara un volumen con nombre para la base.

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
bash gradlew :web01:war
```

El resultado es `web01/build/libs/web01-1.0-SNAPSHOT.war`. El WAR no incorpora una implementación Jakarta REST; el servidor debe proporcionarla. Los fuentes y el wrapper se versionan; los archivos generados en `build/` no se incluyen.

Para iniciar `web02` mediante Gradle:

```bash
bash gradlew :web02:run
```

O generar su distribución y ejecutar el lanzador con sus dependencias:

```bash
bash gradlew :web02:installDist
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

API de consulta de libros e inventario con Java 25, Jakarta REST, JSON-B y Panache. Expone `GET /books` y `GET /books/{isbn}`. El detalle obtiene los autores por HTTP mediante un cliente REST que usa SmallRye Stork para elegir una instancia de `app-authors`. Stork descubre las instancias en Consul y selecciona por `round-robin`. `GET /books` añade el puerto de autores seleccionado a cada título. El detalle añade el puerto local de libros al título. `GET /books/test` muestra la dirección elegida sin llamar a `app-authors`. [Guía de app-books](app-books/README.md)

`app-books` también se registra en Consul con un chequeo HTTP a `/ping`. [Configuración de Stork](app-books/README.md#balanceo-con-smallrye-stork) · [Registro de libros en Consul](app-books/README.md#registro-en-consul)

### Arrancar autores y libros

El flujo de terminal incluye la preparación del JDK, el arranque de Consul y PostgreSQL, y las comprobaciones de ambas APIs. [Ejecutar desde la terminal de Ubuntu](#ejecutar-desde-la-terminal-de-ubuntu)

| Proceso | Puerto en el equipo |
| --- | ---: |
| API de autores, primera y segunda instancia | 8070 y 8071 |
| API de libros | 8080 |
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

## Práctica 6: app-customers — Spring Boot y Consul

Módulo Spring Boot con Spring MVC y Actuator. Escucha en `8090` y, en el arranque normal, registra el servicio `app-customers` en el agente Consul de `localhost:8500`. Por ahora se puede comprobar el estado del servidor con `GET /actuator/health`. [Guía de app-customers](app-customers/README.md)

## Estado del proyecto

| Módulo | Estado actual |
| --- | --- |
| [web01](web01/README.md) | WAR con página estática y saludo Jakarta REST. El endpoint requiere un servidor externo que proporcione una implementación compatible. |
| [web02](web02/README.md) | Servicio autónomo con RESTEasy y Undertow. Expone el saludo en `GET /api/hola/{name}` y se ejecuta con Gradle o el lanzador de la distribución. |
| [web03](web03/README.md) | API Helidon SE de solo lectura. `GET /books` devuelve JSON desde su propia base `web03-db`, cuya tabla de demostración se prepara manualmente. |
| [app-authors](app-authors/README.md) | API de autores. Administra el esquema compartido con Flyway hasta `1.0.3`. Para la práctica se ejecutan dos instancias en `8070` y `8071`. |
| [app-books](app-books/README.md) | API de libros e inventario. Usa Stork con Consul y `round-robin` para llamar a autores. `/books/test` muestra la instancia seleccionada. |
| [app-customers](app-customers/README.md) | Módulo Spring Boot con Actuator y registro automático en Consul. La API de clientes está pendiente. |

En una prueba previa sobre PostgreSQL 18.6, las tres migraciones reprodujeron el esquema y los datos de los scripts manuales en una base temporal. También se verificó el arranque de `app-authors` sobre una base existente con baseline `1.0.3` y la respuesta HTTP 200 de `GET /authors`.

## Organización del repositorio

La rama única es `main`. Integra los seis módulos y conserva el historial de las antiguas ramas `main` y `master` mediante un commit de fusión.

La documentación original de `master` conserva el contexto de publicación de las primeras prácticas. Para la estructura y los comandos actuales, usar este README y los de cada módulo. [Archivo histórico](docs/historial/README-master.md)

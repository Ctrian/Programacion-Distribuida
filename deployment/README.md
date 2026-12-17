# Práctica de proxy inverso con Caddy y Traefik

**Inicio rápido** · [Docker Compose en Ubuntu](#levantar-los-proxies-con-docker-compose) · [Instalación directa](#instalar-caddy-y-traefik-en-ubuntu) · [Probar las rutas](#ver-el-recorrido-de-las-peticiones)

Los dos programas funcionan como **proxies inversos**. El navegador llama al proxy, que recibe la petición en nombre de las APIs, elige una aplicación por la ruta y le pide la respuesta. Por ejemplo, `/app-authors/authors/1` llega al proxy y este reenvía `/authors/1` a una de las instancias de autores. El prefijo `/app-authors` solo sirve para elegir el destino.

```text
                          ┌── app-authors :8070
                          │
Navegador ──► Caddy ──────┼── app-authors :8071
              :9090       │
                          ├── app-books   :8080
                          │
                          └── app-customers :8090
```

El navegador solo necesita conocer el puerto del proxy. Puedes hacer la misma prueba con Traefik en `7070`. Ambos escuchan en `127.0.0.1`, así que puedes practicar en tu equipo sin publicar las APIs en Internet. Para probar los pedidos, inicia también `app-customers`. La [arquitectura general](../README.md#recorrido-de-un-pedido) muestra el recorrido completo.

> [!WARNING]
> **Ambos proxies tienen una lista fija de destinos en esta práctica.** Caddy lee el [Caddyfile](proxy-caddy/Caddyfile) y Traefik usa el proveedor de archivos de [traefik.yml](proxy-traefik/traefik.yml) para leer [routes.yml](proxy-traefik/routes.yml). Traefik puede detectar cambios en el archivo, pero aquí no consulta Consul Catalog. Registrar una tercera réplica en Consul por sí solo no la añade a ninguno de los dos proxies.

## Qué resuelve en Programación Distribuida

La práctica separa el enrutamiento de entrada y el descubrimiento entre servicios. Compara el mismo pedido en ambos proxies y observa qué réplica recibió cada consulta. Al detener una instancia podrás distinguir qué componente detecta el fallo y qué rutas siguen disponibles.

| Concepto | Pregunta que resuelve | Ejemplo en esta práctica |
| --- | --- | --- |
| Service Discovery | ¿Qué instancias existen? | Stork consulta en Consul las réplicas registradas de `app-authors`. |
| Health Check | ¿Cuáles están disponibles? | Consul y cada proxy comprueban `/ping` de forma independiente. |
| Load Balancing | ¿A cuál envío esta petición? | El proxy elige para el navegador. Stork elige cuando `app-books` llama a autores. |
| Round Robin | ¿En qué orden reparto las peticiones? | Con dos réplicas sanas se alternan `8070` y `8071`. Si solo queda `8071`, recibe todos los turnos. |
| Reverse Proxy | ¿Cómo accedo a varios servicios por una dirección común? | El navegador usa `127.0.0.1:9090` y Caddy distingue autores, libros y clientes por el prefijo de la ruta. |

## Quién reparte las peticiones

```mermaid
flowchart LR
    Client["Navegador o curl"] --> Proxy["Caddy · 9090 o Traefik · 7070"]
    Proxy -->|"/app-customers → /customers"| Customers["app-customers · 8090"]
    Proxy -->|"/app-books → /books"| Books["app-books · 8080"]
    Customers -->|"Stork elige por ISBN"| Books
    Customers -->|"Stork elige por ISBN"| Replica["app-books · 8081"]
    Replica -->|"Stork elige autores"| Authors
    Customers -.->|"Descubre libros"| Consul
    Proxy -->|"/app-authors → /authors"| Authors["app-authors · 8070 y 8071"]
    Books -->|"HTTP a /authors/find/{isbn}"| Authors
    Books -.->|"Stork descubre instancias"| Consul["Consul · 8500"]
    Authors -.->|"Registra cada instancia como app-authors"| Consul
```

Cuando consultas un autor directamente, el proxy elige entre `8070` y `8071`. Cuando consultas un libro, el proxy lo envía a `8080` y **Stork** elige la réplica para la llamada interna a autores. Cada uno lleva su propio turno. Puedes comparar [los dos recorridos](../README.md#probar-los-proxies-de-la-práctica) con la misma pareja de réplicas.

| Petición al proxy | Destino configurado | Quién elige después |
| --- | --- | --- |
| `/app-authors/authors/1` | `8070` o `8071` | El proxy toma la única decisión de balanceo. |
| `/app-books/books/978-0134686097` | `8080` | Stork en libros elige autores. |
| `/app-customers/customers/1` | `8090` | Stork en clientes elige libros en `8080` o `8081`. Cada réplica de libros elige autores. |

En Caddy, [`handle_path`](https://caddyserver.com/docs/caddyfile/directives/handle_path) elimina `/app-customers`. Traefik hace lo mismo con `strip-customers-prefix`. Por eso ambas rutas terminan en `GET /customers/1` y el chequeo del destino usa `/ping`.

## Cómo añadir una tercera réplica

Supón que inicias `app-authors` en `8072` y Consul la marca como sana. Stork podrá elegirla cuando actualice su lista. Para que también reciba peticiones directas del navegador, actualiza el proxy que estés usando.

| Proxy | Cambio para incluir `8072` |
| --- | --- |
| Caddy | Añade `http://127.0.0.1:8072` al final de la línea `reverse_proxy` de autores, antes de la llave. Desde `deployment/proxy-caddy`, ejecuta `caddy validate --config Caddyfile` y luego [`caddy reload --config Caddyfile`](https://caddyserver.com/docs/command-line#caddy-reload). |
| Traefik | En `routes.yml`, añade `- url: http://127.0.0.1:8072` a `http.services.authors.loadBalancer.servers`. El [proveedor de archivos](https://doc.traefik.io/traefik/providers/file/) vigila los cambios por defecto. Comprueba el nuevo destino en el panel. |

Con el proveedor [Consul Catalog](https://doc.traefik.io/traefik/providers/consul-catalog/) configurado, Traefik podría descubrir las réplicas desde el catálogo sin escribir cada puerto en el archivo. Esa integración es opcional.

## Levantar los proxies con Docker Compose

Esta opción ejecuta [Caddy](https://hub.docker.com/_/caddy) y [Traefik](https://hub.docker.com/_/traefik) en contenedores con Docker Engine en Linux. Los servicios Java siguen en tu equipo. Consul y PostgreSQL se arrancan [por separado](../README.md#ejecutar-desde-la-terminal-de-ubuntu). Puedes saltarte la instalación de los binarios.

### Preparar el entorno

Desde la raíz de `Programacion-Distribuida`, comprueba que Docker responda y que los puertos estén libres. Si el último comando no imprime nada, puedes continuar. Si aparece `9090`, revisa si está activo Adminer de `web03`. Detén cualquier copia anterior de los proxies que ocupe esos puertos.

```bash
docker compose version
docker info --format '{{.ServerVersion}}'
ss -ltn | grep -E ':(9090|7070|8888|2019) '
```

Para probar el balanceo directo basta con las dos instancias de autores en `8070` y `8071` y sus dependencias. Para probar libros añade `app-books` en `8080`. Para el pedido completo inicia también [clientes en 8090 y la réplica de libros en 8081](../README.md#iniciar-clientes-y-la-segunda-instancia-de-libros).

### Preparar el archivo una sola vez

Guarda este ejemplo como `deployment/docker-compose.yml`. El nombre del proyecto separa los dos proxies de los contenedores de PostgreSQL y Adminer.

```yaml
name: distribuida-proxies
services:
  caddy:
    image: caddy:2.11.9-alpine
    network_mode: host
    working_dir: /srv
    volumes:
      - ./proxy-caddy:/etc/caddy:ro

  traefik:
    image: traefik:v3.8.2
    network_mode: host
    working_dir: /etc/traefik
    command: ["--configFile=/etc/traefik/traefik.yml"]
    volumes:
      - ./proxy-traefik:/etc/traefik:ro
```

La [red del anfitrión](https://docs.docker.com/engine/network/drivers/host/) permite que los dos contenedores usen `127.0.0.1` para llegar a las APIs locales. Por eso el ejemplo omite `ports`. Los directorios se montan en modo de solo lectura. Traefik busca `routes.yml` en su directorio de trabajo y Caddy escribe `caddy-access.log` en `/srv` dentro del contenedor.

### Arrancar y comprobar

Ejecuta los comandos desde la raíz del repositorio. La primera vez, Compose descarga las imágenes que falten. En los siguientes arranques basta con repetir el comando `up -d`.

```bash
docker compose -f deployment/docker-compose.yml config --quiet
docker compose -f deployment/docker-compose.yml up -d
docker compose -f deployment/docker-compose.yml ps
```

Comprueba que ambos servicios figuren como `Up`. Abre el [panel de Traefik](http://127.0.0.1:8888/dashboard/) con la barra final. En **HTTP Routers** deben aparecer `authors@file`, `books@file` y `customers@file`. El panel local está configurado sin autenticación.

Con autores en ejecución, estas dos peticiones deben devolver `pong`. Después prueba [las consultas y el balanceo](#ver-el-recorrido-de-las-peticiones).

```bash
curl -fsS -w '\n' http://127.0.0.1:9090/app-authors/ping
curl -fsS -w '\n' http://127.0.0.1:7070/app-authors/ping
```

### Diagnóstico y cambios de configuración

Si un contenedor termina al arrancar, revisa `ps -a` y los registros. Si el proxy devuelve HTTP 502 o 503, prueba primero `curl http://127.0.0.1:8070/ping` y repite en `8071`. Tras recuperar una réplica, espera al siguiente chequeo de salud.

```bash
docker compose -f deployment/docker-compose.yml ps -a
docker compose -f deployment/docker-compose.yml logs --tail 30 caddy traefik
docker compose -f deployment/docker-compose.yml exec caddy tail -n 10 /srv/caddy-access.log
```

Si editas el `Caddyfile`, valida y recarga la configuración dentro del contenedor. El puerto local `2019` corresponde a la API de administración de Caddy.

```bash
docker compose -f deployment/docker-compose.yml exec caddy caddy validate --config /etc/caddy/Caddyfile
docker compose -f deployment/docker-compose.yml exec caddy caddy reload --config /etc/caddy/Caddyfile
```

Traefik vigila `routes.yml`. Si cambias `traefik.yml`, reinicia el servicio con `docker compose -f deployment/docker-compose.yml restart traefik`. Para finalizar, sigue los [pasos de cierre](#detener-la-práctica).

## Instalar Caddy y Traefik en Ubuntu

Los siguientes comandos instalan los ejecutables oficiales para **Ubuntu x86_64 (amd64)** en `~/.local/bin` para tu usuario. Puedes ejecutar cada proxy en primer plano y detenerlo con `Ctrl+C`. Si ya tienes los ejecutables, comprueba sus versiones y continúa con [el arranque](#arrancar-los-procesos).

Comprueba la arquitectura con `uname -m`. Si devuelve `x86_64`, abre Bash y ejecuta el bloque completo. Necesitas `curl`, `tar` y `sha256sum`. El bloque verifica las sumas SHA-256 publicadas en las versiones de [Caddy 2.11.9](https://github.com/caddyserver/caddy/releases/tag/v2.11.9) y [Traefik 3.8.2](https://github.com/traefik/traefik/releases/tag/v3.8.2) antes de instalar los binarios. Si ya hay archivos con esos nombres en `~/.local/bin`, la instalación los reemplaza.

```bash
(
  set -eu
  test "$(uname -m)" = x86_64 || { echo "Estos archivos requieren x86_64"; exit 1; }
  temporal=$(mktemp -d)
  cd "$temporal"
  curl -fL --retry 2 -o caddy.tar.gz \
    https://github.com/caddyserver/caddy/releases/download/v2.11.9/caddy_2.11.9_linux_amd64.tar.gz
  curl -fL --retry 2 -o traefik.tar.gz \
    https://github.com/traefik/traefik/releases/download/v3.8.2/traefik_v3.8.2_linux_amd64.tar.gz
  echo '5b8cb7faf8726a2028ad96a66e54e6e81e8f361bc6175e5d22bbd997cc5177fb  caddy.tar.gz' | sha256sum -c -
  echo 'f2e544f0d445b084085cedde63385810ad28713edecbc6f37969bceb7f407b34  traefik.tar.gz' | sha256sum -c -
  tar -xzf caddy.tar.gz caddy
  tar -xzf traefik.tar.gz traefik
  mkdir -p "$HOME/.local/bin"
  install -m 755 caddy traefik "$HOME/.local/bin/"
  rm -f caddy.tar.gz traefik.tar.gz caddy traefik
  cd "$HOME"
  rmdir "$temporal"
)
```

Comprueba la instalación. Si abres otra terminal y el comando no aparece, vuelve a ejecutar la línea de `export` en esa terminal.

```bash
export PATH="$HOME/.local/bin:$PATH"
caddy version
traefik version
```

Para otra arquitectura o versión, elige los archivos correspondientes en las [descargas de Caddy](https://caddyserver.com/download) y las [publicaciones de Traefik](https://github.com/traefik/traefik/releases). Cada archivo tiene su propia suma de comprobación.

## Arrancar los procesos

1. Desde la raíz de `Programacion-Distribuida`, prepara [el JDK, Consul, PostgreSQL y los servicios](../README.md#ejecutar-desde-la-terminal-de-ubuntu). Para el recorrido completo, incluye [clientes y la segunda instancia de libros](../README.md#iniciar-clientes-y-la-segunda-instancia-de-libros).
2. Comprueba las cinco respuestas `pong` y que el pedido directo devuelva sus libros antes de probar los proxies.

   ```bash
   for puerto in 8070 8071 8080 8081 8090; do
     printf '%s ' "$puerto"
     curl -fsS -w '\n' "http://127.0.0.1:$puerto/ping"
   done
   curl -fsS -w '\n' http://127.0.0.1:8090/customers/1
   ```

3. Comprueba los puertos con `ss -ltn | grep -E ':(9090|7070|8888) '`. Si ya usas los proxies en Docker, detén esas instancias antes de iniciar los binarios en los mismos puertos. Adminer de `web03` también usa `9090`.

### Caddy

Desde la raíz del repo, abre una terminal para Caddy. El archivo `caddy-access.log` se crea en `deployment/proxy-caddy` al ejecutar desde esa carpeta.

```bash
export PATH="$HOME/.local/bin:$PATH"
cd deployment/proxy-caddy
caddy validate --config Caddyfile
caddy run --config Caddyfile
```

En el [Caddyfile](proxy-caddy/Caddyfile), `handle_path` elige la ruta y quita el prefijo. [`reverse_proxy`](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy) indica los destinos y `round_robin` reparte las peticiones a autores por turnos. Esta configuración de Caddy no incluye un panel web. Puedes observar las peticiones con `tail -f caddy-access.log` desde otra terminal en la misma carpeta.

### Traefik

Desde la raíz del repo, abre otra terminal para Traefik. `traefik.yml` define los puertos y carga `routes.yml` desde este directorio.

```bash
export PATH="$HOME/.local/bin:$PATH"
cd deployment/proxy-traefik
traefik --configFile=traefik.yml
```

El [panel de Traefik](https://doc.traefik.io/traefik/operations/dashboard/) viene incluido en el ejecutable. Con Traefik en marcha abre el [panel local](http://127.0.0.1:8888/dashboard/) con la barra final. En **HTTP Routers** aparecen `authors@file`, `books@file` y `customers@file`. En **HTTP Services** puedes ver los destinos de cada ruta. En la terminal, el campo `ServiceURL` del registro de acceso indica qué dirección atendió la petición. El panel queda accesible sin autenticación en la misma máquina.

El [archivo de rutas](proxy-traefik/routes.yml) define los tres destinos por prefijo. Cada `router` reconoce el prefijo, `stripPrefix` lo quita y `loadBalancer` elige un destino sano de la lista.

## Ver el recorrido de las peticiones

Con ambos proxies iniciados, ejecuta estos comandos desde otra terminal.

```bash
for proxy in 9090 7070; do
  printf '\nProxy en el puerto %s\n' "$proxy"
  for intento in 1 2 3 4; do
    curl -fsS -w '\n' "http://127.0.0.1:$proxy/app-authors/authors/1"
  done
  curl -fsS -w '\n' "http://127.0.0.1:$proxy/app-books/books/978-0134686097"
  curl -fsS -w '\n' "http://127.0.0.1:$proxy/app-customers/customers/1"
done
```

- La consulta del autor muestra `(8070)` y `(8071)` por turnos si ambas instancias están sanas. El puerto al final del nombre lo añade el propio `app-authors` a su respuesta.
- La consulta del libro devuelve su inventario y sus autores. Los sufijos de esos autores muestran la instancia que eligió **Stork** dentro de libros. Para ver solo la selección de Stork, repite `curl -fsS -w '\n' http://127.0.0.1:8080/books/test`.
- En el pedido 101 se esperan dos ejemplares de *Effective Java* y uno de *Head First Java*. Busca las dos consultas `GET /books/` en las terminales de libros. `/app-customers/customers/test` solo muestra qué instancia selecciona Stork.

## Qué pasa si se detiene una réplica

**Round robin** reparte las peticiones por turnos entre los destinos disponibles. **Los chequeos de salud** determinan qué destinos siguen disponibles.

- Caddy y [Traefik](https://doc.traefik.io/traefik/reference/routing-configuration/http/load-balancing/service/) consultan `/ping` cada 10 segundos por separado. Cada proxy mantiene su propia lista de destinos sanos.
- [AuthorsLifeCycle](../app-authors/src/main/java/com/programacion/distribuida/authors/AuthorsLifeCycle.java) registra en Consul la URL de `/ping` y el intervalo de 10 segundos. El agente de Consul ejecuta la comprobación. [Stork](https://smallrye.io/smallrye-stork/latest/service-discovery/consul/) solicita las instancias sanas y [app-books](../app-books/src/main/resources/application.properties) configura 5 segundos de caché para ese descubrimiento.

Si `8070` se cae de golpe, Stork todavía puede elegirla hasta que Consul detecte el fallo y Stork actualice su lista. Al detener Quarkus con Ctrl+C, la aplicación intenta retirar su registro de inmediato. Al reiniciarla, Stork podrá volver a elegirla cuando Consul la devuelva como [`passing`](https://developer.hashicorp.com/consul/api-docs/health) y se actualice la caché. El panel de Consul permite observar el estado sin intervenir en la selección.

Prueba con la misma URL, por ejemplo [el autor 1 a través de Caddy](http://127.0.0.1:9090/app-authors/authors/1). Fíjate en el último puerto del nombre del autor.

| Paso | Resultado esperado |
| --- | --- |
| Refresca varias veces con las dos réplicas sanas. | Los turnos alternan entre `8070` y `8071`. |
| Detén `8070` con Ctrl+C. | Hasta que el proxy detecte la caída, alguna petición podría fallar. |
| Repite la consulta cuando el proxy haya descartado `8070`. | Todas las peticiones van a `8071`. Esa instancia recibe toda la carga. |
| Vuelve a iniciar `8070` y espera a que pase el chequeo. | El proxy vuelve a repartir las peticiones entre las dos réplicas. |

Si ambas dejan de responder, el proxy no tiene adónde enviar la petición. Además, [`/ping`](../app-authors/src/main/java/com/programacion/distribuida/authors/rest/PingRest.java) solo devuelve `pong`. Una instancia puede responder a ese chequeo y fallar al consultar PostgreSQL.

**Prueba con libros.** Detén solo la instancia de `8081` y espera a que Consul y Stork actualicen la lista. Consulta `/app-customers/customers/test` y luego `/app-customers/customers/1` en ambos proxies. La instancia de `8080` debería recibir las consultas de los dos ISBN. Si en cambio se detiene `8080`, la ruta directa `/app-books/...` pierde su único destino, aunque clientes todavía pueda descubrir `8081`.

## Detener la práctica

Si usaste Docker Compose, ejecuta desde la raíz el siguiente comando. Elimina los dos contenedores de los proxies y conserva las imágenes. Si quieres guardar el registro de acceso de Caddy, cópialo antes con `docker compose -f deployment/docker-compose.yml cp caddy:/srv/caddy-access.log deployment/proxy-caddy/caddy-access.log`.

```bash
docker compose -f deployment/docker-compose.yml down
```

Si ejecutaste los binarios directamente, detén cada proxy con `Ctrl+C`. En ambos casos, detén después las instancias Java y deja Consul activo hasta que se retiren los servicios. Sigue los [pasos de cierre](../README.md#revisar-y-detener-procesos) para detener la base conservando los contenedores.

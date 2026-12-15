# Práctica de proxy inverso con Caddy y Traefik

Los dos programas funcionan como **proxies inversos**. El navegador llama al proxy, que recibe la petición en nombre de las APIs, elige una aplicación por la ruta y le pide la respuesta. Por ejemplo, `/app-authors/authors/1` llega al proxy y este reenvía `/authors/1` a una de las instancias de autores. El prefijo `/app-authors` solo sirve para elegir el destino.

```mermaid
flowchart LR
    Client["Navegador o curl"] --> Proxy["Caddy · 9090 o Traefik · 7070"]
    Proxy -->|"/app-books → /books"| Books["app-books · 8080"]
    Proxy -->|"/app-authors → /authors"| Authors["app-authors · 8070 y 8071"]
    Books -->|"HTTP a /authors/find/{isbn}"| Authors
    Books -.->|"Stork descubre instancias"| Consul["Consul · 8500"]
    Authors -.->|"Registra cada instancia como app-authors"| Consul
```

El proxy elige la réplica para una consulta de autores que tú le envías. Si pides un libro, el proxy entrega tu petición a `app-books` y **Stork** elige la réplica para la llamada que libros hace a autores. Son dos selecciones independientes.

## Arrancar los procesos

1. Usa tu PostgreSQL y Consul existentes. Desde la raíz del repo, sigue [el arranque de las dos instancias de autores y la instancia de libros](../README.md#iniciar-los-servicios-de-autores-y-libros). Si ya estaban arrancadas con el código anterior, recompila y reinicia las APIs para que sirvan la respuesta de esta práctica.
2. En otra terminal, comprueba que respondan los tres destinos. Los dos proxies usan estas mismas rutas para verificar la salud de cada instancia.

   ```bash
   for puerto in 8070 8071 8080; do
     curl -fsS -w '\n' "http://127.0.0.1:$puerto/ping"
   done
   ```

3. Para usar binarios independientes en esta máquina, descarga los archivos **Linux amd64** de las distribuciones oficiales y descomprímelos. Puedes colocar los ejecutables `caddy` y `traefik` en tu `PATH` o utilizar su ruta absoluta. Si el ejecutable quedó sin permiso de ejecución al descomprimirlo, aplica `chmod +x` al archivo. Los comandos siguientes los ejecutan en primer plano. [Instalar Caddy](https://caddyserver.com/docs/install) · [Instalar Traefik](https://doc.traefik.io/traefik/getting-started/install-traefik/)

### Caddy

Desde la raíz del repo, abre una terminal para Caddy. El archivo `caddy-access.log` se crea en `deployment/proxy-caddy` al ejecutar desde esa carpeta.

```bash
cd deployment/proxy-caddy
caddy validate --config Caddyfile
caddy run --config Caddyfile
```

En el [Caddyfile](proxy-caddy/Caddyfile), `handle_path` elige la ruta y quita el prefijo. `reverse_proxy` indica los destinos y `round_robin` reparte las peticiones a autores por turnos. Se comprueba `/ping` cada diez segundos.

### Traefik

Desde la raíz del repo, abre otra terminal para Traefik. `traefik.yml` define los puertos y carga `routes.yml` desde este directorio.

```bash
cd deployment/proxy-traefik
traefik --configFile=traefik.yml
```

Abre el panel local de Traefik. En **HTTP Routers** aparecen `authors@file` y `books@file`. En **HTTP Services** puedes ver los destinos de cada ruta. En la terminal, el campo `ServiceURL` del registro de acceso indica qué dirección atendió la petición. El panel queda accesible sin autenticación en la misma máquina. [Panel local](http://127.0.0.1:8888/dashboard/)

El [archivo de rutas](proxy-traefik/routes.yml) completa la parte que faltaba en el ZIP. Cada `router` reconoce el prefijo, `stripPrefix` lo quita y `loadBalancer` elige un destino sano de la lista.

## Ver el recorrido de las peticiones

Con ambos proxies iniciados, ejecuta estos comandos desde otra terminal.

```bash
for proxy in 9090 7070; do
  printf '\nProxy en el puerto %s\n' "$proxy"
  for intento in 1 2 3 4; do
    curl -fsS -w '\n' "http://127.0.0.1:$proxy/app-authors/authors/1"
  done
  curl -fsS -w '\n' "http://127.0.0.1:$proxy/app-books/books/978-0134686097"
done
```

- La consulta del autor muestra `(8070)` y `(8071)` por turnos si ambas instancias están sanas. El puerto al final del nombre lo añade el propio `app-authors` a su respuesta.
- La consulta del libro devuelve su inventario y sus autores. Los sufijos de esos autores muestran la instancia que eligió **Stork** dentro de libros. Para ver solo la selección de Stork, repite `curl -fsS -w '\n' http://127.0.0.1:8080/books/test`.
- Si detienes una réplica de autores y dejas pasar un ciclo del chequeo de salud, las siguientes peticiones directas a autores por ambos proxies deben llegar a la réplica que sigue activa. Si arrancas una tercera en `8073`, Stork podrá descubrirla cuando esté sana en Consul. Para que los proxies también la usen, añade esa dirección a sus listas de destinos.
- `app-customers` participa en el registro de Consul. Su estado se comprueba directamente en `http://127.0.0.1:8090/actuator/health`, si está arrancada. La práctica define rutas de proxy para autores y libros.

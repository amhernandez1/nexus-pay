# Nexus Pay web

Interfaz en español para operaciones simuladas en XTS. La API se ejecuta en Spring Boot y PostgreSQL 17. React usa rutas relativas bajo `/api` a través del proxy HTTPS de Vite.

## Inicio local

El entorno verificado utiliza Java 25, Docker Desktop, Node.js 24.24.0 y npm 11.21.3. Los comandos se ejecutan desde la raíz del proyecto con Bash o Zsh. En otro equipo, instala las herramientas para su sistema operativo y comprueba que estén en el `PATH`. El [README principal](../README.md) describe los requisitos de portabilidad.

### Preparar HTTPS local

Utiliza un certificado de servidor con `localhost` en el nombre alternativo DNS y su clave privada. Si ya dispones de ambos, comprueba su vigencia y la confianza del navegador. En un entorno nuevo puedes usar la autoridad de certificación de desarrollo de tu equipo. Por ejemplo, con `mkcert` instalado como herramienta local, ejecuta estos comandos solo si las rutas de destino están libres.

```sh
umask 077
mkdir -p "$HOME/.local/share/nexus-pay"
mkcert -install
mkcert -cert-file "$HOME/.local/share/nexus-pay/localhost.crt" \
  -key-file "$HOME/.local/share/nexus-pay/localhost.key" localhost
```

La instalación de la autoridad local modifica la confianza del equipo. Revisa las solicitudes del sistema y conserva la clave de la autoridad fuera del proyecto. Los archivos de cada equipo son privados. Comprueba la confianza en el navegador que utilizarás antes de acceder a la aplicación.

### Terminal 1 · PostgreSQL y Spring Boot

Inicia Docker con Compose y prepara `.env` según la [guía de persistencia](../docs/05-local-persistence.md). Conserva los valores originales de conexión si el volumen ya existe.

```sh
docker compose up -d --wait postgres
(
  set -a
  . ./.env
  set +a
  SERVER_ADDRESS=127.0.0.1 ./mvnw spring-boot:run
)
```

La API escucha en `127.0.0.1:8080`. Flyway aplica las migraciones pendientes. La sesión mantiene el plazo de 30 minutos y las cookies seguras de la configuración original.

### Terminal 2 · React y Vite

```sh
node --version
npm --version
cd frontend
npm ci
export NEXUS_DEV_KEY_PATH="$HOME/.local/share/nexus-pay/localhost.key"
export NEXUS_DEV_CERT_PATH="$HOME/.local/share/nexus-pay/localhost.crt"
npm run dev
```

Sustituye las dos rutas por las de tu certificado de confianza para `localhost` y su clave privada. Los archivos deben quedar fuera del repositorio. Abre [https://localhost:5173](https://localhost:5173) en un navegador que confíe en el certificado.

En macOS, WebKit aceptó el certificado local de la prueba y Chromium lo rechazó. Para revisar la confianza del llavero, utiliza el comando `security` después de definir las rutas.

```sh
security verify-cert -c "$NEXUS_DEV_CERT_PATH" -p ssl -s localhost
```

## Pruebas y compilación

Desde `frontend/`, ejecuta `npm test` y `npm run build`. La compilación genera `dist/` y funciona sin certificados. Para las pruebas del backend, ejecuta `./mvnw verify` desde la raíz con Docker activo. Testcontainers prepara PostgreSQL aislado.

## Recorrido de verificación

1. Registra una identidad ficticia con un correo de prueba y una contraseña de al menos 12 caracteres. Inicia sesión.
2. Crea dos cuentas y copia el UUID de la primera. Selecciona la segunda y deposita 100,10 XTS.
3. Retira 0,10 XTS y transfiere 30,01 XTS a la primera cuenta. Comprueba los saldos de 69,99 y 30,01 XTS.
4. Abre el historial, consulta el comprobante y revisa la transferencia recibida en la otra cuenta. La página muestra hasta cinco movimientos.
5. Cierra sesión desde Perfil. Recarga y comprueba que aparece el formulario de acceso.

El cliente conserva el token CSRF y la instrucción de transferencia en memoria. Si se pierde la respuesta, la confirmación permite repetir la misma transferencia con su clave original. Tras cerrar el diálogo o recargar, revisa los saldos y el historial antes de iniciar otra operación. Un depósito o retiro con respuesta incierta requiere una decisión explícita después de revisar los movimientos.

Los importes se validan en centésimas con `BigInt` y se envían como literales decimales JSON. Los saldos y movimientos proceden de la API. El comprobante de una transferencia repetida muestra el saldo original de la operación. El resumen consulta el saldo actual por separado.

Consulta los [contratos HTTP y la integración web](../docs/12-web-integration.md) para los detalles de sesión, paginación y errores.

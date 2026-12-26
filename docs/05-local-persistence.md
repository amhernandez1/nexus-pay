# Persistencia local

Ejecuta los comandos desde la raíz del proyecto con Java 25, Docker en ejecución y Docker Compose. El servicio `postgres` publica PostgreSQL 17 en `127.0.0.1:5433` y almacena los datos en el volumen `postgres_data` del proyecto Compose.

## Configurar el entorno

Si todavía no tienes un archivo `.env`, crea uno a partir de la plantilla y sustituye la contraseña de ejemplo por una contraseña local.

```sh
cp -n .env.example .env
chmod 600 .env
```

Compose lee `.env` automáticamente. `POSTGRES_DB`, `POSTGRES_USER` y `POSTGRES_PASSWORD` inicializan la base cuando el volumen está vacío. En un volumen existente, conserva los valores de conexión originales. Si el puerto está ocupado, cambia `POSTGRES_PORT` antes de iniciar el servicio.

## Iniciar PostgreSQL y Spring Boot

```sh
docker compose up -d --wait postgres
docker compose ps
```

Compose espera a que `pg_isready` confirme que PostgreSQL acepta conexiones. Para que Spring Boot reciba las mismas variables, expórtalas en una subshell de zsh o Bash.

```sh
(
  set -a
  . ./.env
  set +a
  ./mvnw spring-boot:run
)
```

Al arrancar, Flyway aplica las migraciones pendientes de `src/main/resources/db/migration/`. La versión `V1__create_users.sql` crea la tabla `users` y `V2__create_accounts.sql` crea `accounts` con su clave foránea e índice por titular. La versión `V3__create_movements.sql` crea `movements` con su clave foránea e índice por cuenta, fecha e identificador. La versión `V4__create_transfers_and_idempotency.sql` añade `transfers` e `idempotency_keys` y amplía `movements` con `transfer_id`. Flyway registra las versiones en `flyway_schema_history` y Hibernate usa `ddl-auto=validate` para comprobar el esquema. El controlador JDBC omite los detalles de errores del servidor que pueden contener valores de las filas.

Para probar la API por HTTP en la interfaz local, sigue las guías de [registro y autenticación](06-user-authentication.md), [cuentas y saldos](07-accounts.md), [depósitos y retiros](08-deposits-and-withdrawals.md), [transferencias](09-transfers-and-idempotency.md) e [historial](10-movement-history.md). La cookie de sesión usa `Secure` por defecto.

## Ejecutar las pruebas

```sh
./mvnw clean verify
```

Testcontainers requiere Docker en ejecución. Spring Boot inicia un PostgreSQL temporal por contexto de prueba y obtiene la conexión con `@ServiceConnection`. Las pruebas funcionan sin levantar Compose ni cargar `.env`.

## Detener el entorno

Pulsa `Ctrl+C` en la terminal de Spring Boot y detén PostgreSQL. El volumen conserva los datos para el siguiente arranque.

```sh
docker compose stop postgres
```

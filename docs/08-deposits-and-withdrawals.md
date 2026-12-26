# Depósitos y retiros

El módulo `transaction` implementa RF-06 y RF-07 para una cuenta propia. Cada solicitud confirmada produce un movimiento y devuelve el saldo resultante de esa operación.

## Contrato HTTP

Ambas rutas requieren una sesión autenticada, un token CSRF vigente y un cuerpo `application/json` con `accountId` (UUID) y `amount` (decimal). El titular se obtiene del principal de la sesión y la moneda procede de la cuenta.

| Ruta | Efecto | Respuesta |
| --- | --- | --- |
| `POST /api/transactions/deposits` | Suma el importe al saldo y registra `DEPOSIT`. | HTTP 201 |
| `POST /api/transactions/withdrawals` | Resta el importe y registra `WITHDRAWAL`. Se permite retirar el saldo completo. | HTTP 201 |

Ejemplo de depósito sobre una cuenta con saldo cero.

```json
{"accountId":"a3892acf-19b3-46f0-85e1-96516c63425a","amount":0.10}
```

El servidor genera el identificador y la fecha UTC del movimiento. El importe es positivo en ambos tipos de operación.

```json
{
  "movementId": "7de78730-2e79-42ee-b736-1f3b267a3e16",
  "accountId": "a3892acf-19b3-46f0-85e1-96516c63425a",
  "type": "DEPOSIT",
  "amount": 0.10,
  "currency": "XTS",
  "createdAt": "2026-12-25T20:00:00.123456Z",
  "resultingBalance": 0.10
}
```

Los errores JSON incluyen `code`, `message` y, cuando corresponde, `fields`. Una operación rechazada conserva el saldo y los movimientos previos. El [contrato de escrituras](02-functional-requirements.md#formato-de-las-escrituras) explica la negociación previa y el riesgo de repetir la operación tras perder la respuesta.

| HTTP | Código | Motivo |
| --- | --- | --- |
| 400 | `INVALID_INPUT` | Falta un campo obligatorio o el importe incumple RN-04. |
| 400 | `INVALID_BODY` | JSON ilegible, propiedades duplicadas, UUID o tipo de dato inválido. |
| 401 | `AUTHENTICATION_REQUIRED` | Falta la sesión autenticada y el CSRF es válido. |
| 403 | `INVALID_CSRF` | Token ausente o inválido. La comprobación CSRF precede a la autorización. |
| 404 | `ACCOUNT_NOT_FOUND` | Cuenta inexistente o ajena. La respuesta es idéntica en ambos casos. |
| 406 | Sin cuerpo | La cabecera `Accept` excluye JSON o es inválida. |
| 409 | `INSUFFICIENT_FUNDS` | El retiro supera el saldo disponible. |
| 409 | `BALANCE_LIMIT_EXCEEDED` | El depósito elevaría el saldo por encima de `999999999.99`. |
| 500 | `INTERNAL_ERROR` | Fallo interno durante el procesamiento. |

## Ejecución y atomicidad

1. `TransactionController` recibe el principal autenticado y valida los campos obligatorios.
2. `TransactionService` inicia una transacción con `@Transactional` y delega el crédito o débito a `AccountService`. La propagación `MANDATORY` exige una transacción activa y evita que el cambio se confirme por separado. [Propagación transaccional en Spring](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/transaction/annotation/Propagation.html)
3. `UserIdentity` resuelve el UUID del titular. `AccountRepository.findForUpdateByIdAndUserId` busca la cuenta por ambos UUID y solicita `PESSIMISTIC_WRITE`. En PostgreSQL con `READ COMMITTED`, una solicitud que espera a otra escritura obtiene la versión actualizada de la fila cuando se libera el bloqueo. [Bloqueos en Spring Data JPA](https://docs.spring.io/spring-data/jpa/reference/jpa/locking.html) y [aislamiento de PostgreSQL 17](https://www.postgresql.org/docs/17/transaction-iso.html)
4. `Account` comprueba el importe mediante `MonetaryRules` y evalúa los fondos disponibles o el saldo máximo bajo el bloqueo. El importe debe ser positivo, de hasta `100000000.00` y con dos decimales como máximo. Se rechazan `1.234` y `1.230` antes de convertirlos a `NUMERIC(11,2)`.
5. `TransactionService` registra un movimiento con el importe y la moneda de la cuenta. Hibernate detecta el cambio del saldo en la entidad gestionada. El cambio y la inserción se confirman juntos. Si la operación falla antes de la confirmación, se revierten ambas escrituras y se libera el bloqueo.

## Persistencia

La migración [V3__create_movements.sql](../src/main/resources/db/migration/V3__create_movements.sql) crea la tabla `movements`. La [migración V4](09-transfers-and-idempotency.md) agrega los movimientos de transferencia. Para depósitos y retiros `transfer_id` permanece nulo.

| Columna | Tipo | Regla |
| --- | --- | --- |
| `id` | `UUID` | Clave primaria generada por JPA. |
| `account_id` | `UUID` | Clave foránea a `accounts.id`. |
| `type` | `VARCHAR(12)` desde V4 | `DEPOSIT` o `WITHDRAWAL` para estas operaciones. |
| `amount` | `NUMERIC(11,2)` | Mayor que cero y menor o igual a `100000000.00`. |
| `currency` | `VARCHAR(3)` | `XTS`. |
| `created_at` | `TIMESTAMPTZ` | Instante de creación con precisión de microsegundos. |

Los seis campos de V3 son obligatorios. El índice `idx_movements_account_created_id` ordena por cuenta, fecha descendente e identificador descendente. Hibernate trata `Movement` como inmutable mediante `@Immutable`. El repositorio permite insertar movimientos nuevos y consultar el [historial paginado](10-movement-history.md).

## Ejemplo local con curl

Inicia la aplicación con el [procedimiento de desarrollo local](06-user-authentication.md#prueba-local-con-curl). En otra terminal, ejecuta este bloque en zsh o Bash con `curl` y `jq`. Cada ejecución crea un usuario ficticio y una cuenta nueva. El token se renueva tras iniciar sesión.

```sh
(
  set -e
  api=http://127.0.0.1:8080/api
  jar=$(mktemp)
  trap 'rm -f "$jar"' EXIT
  email="movement-$(uuidgen)@example.test"
  password='simulated-password-123'

  request() {
    curl -fsS -b "$jar" -c "$jar" "$@"
  }
  csrf() {
    request "$api/auth/csrf" | jq -er '.token'
  }

  token=$(csrf)
  request "$api/users" -H "X-CSRF-TOKEN: $token" -H 'Content-Type: application/json' \
    --data "$(jq -nc --arg email "$email" --arg password "$password" '{$email, $password}')" >/dev/null
  request "$api/auth/login" -H "X-CSRF-TOKEN: $token" \
    --data-urlencode "email=$email" --data-urlencode "password=$password"
  token=$(csrf)
  id=$(request -X POST "$api/accounts" -H "X-CSRF-TOKEN: $token" | jq -er '.id')

  operation() {
    request "$api/transactions/$1" -H "X-CSRF-TOKEN: $token" -H 'Content-Type: application/json' \
      --data "$(printf '{"accountId":"%s","amount":%s}' "$id" "$2")" -w '\nHTTP %{http_code}\n'
  }

  operation deposits 0.10
  operation deposits 0.20
  request "$api/accounts/$id/balance" -w '\nHTTP %{http_code}\n'
  operation withdrawals 0.30
  request "$api/accounts/$id/balance" -w '\nHTTP %{http_code}\n'
  request -X POST "$api/auth/logout" -H "X-CSRF-TOKEN: $token"
)
```

Los depósitos devuelven HTTP 201 con saldos `0.10` y `0.30`. El retiro devuelve HTTP 201 con saldo `0.00`. Las dos consultas devuelven HTTP 200 y confirman `0.30` y `0.00`, respectivamente.

## Verificación automatizada

Ejecuta `./mvnw clean verify` con Docker activo. Testcontainers crea PostgreSQL aislado. Las pruebas concurrentes mantienen la fila ocupada en una tercera transacción hasta observar en `pg_locks` que ambas solicitudes esperan. Al liberarla, dos retiros de `80.00` sobre `100.00` producen un 201 y un 409, con saldo `20.00` y un único retiro. Dos depósitos de `0.10` y `0.20` producen dos movimientos y saldo `0.30`.

La prueba de reversión introduce una excepción en `beforeCommit` solo en el entorno de pruebas. Primero fuerza el envío de las escrituras a PostgreSQL y observa el saldo de `20.00` y dos movimientos. Tras el fallo, una lectura independiente confirma el saldo de `100.00` y únicamente el depósito inicial.

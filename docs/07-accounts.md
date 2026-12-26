# Creación y listado de cuentas, titularidad y saldo

El módulo `account` implementa RF-03, RF-04, RF-05 y RF-11 para cuentas personales. Cada solicitud de creación genera un UUID distinto. El titular puede crear varias cuentas y consultar el saldo de cada una de ellas.

## Persistencia

Flyway aplica [V2__create_accounts.sql](../src/main/resources/db/migration/V2__create_accounts.sql) después de la migración de usuarios.

| Columna | Tipo | Regla |
| --- | --- | --- |
| `id` | `UUID` | Clave primaria generada por JPA. |
| `user_id` | `UUID` | Titular obligatorio. La clave foránea `fk_accounts_user` apunta a `users.id`. |
| `balance` | `NUMERIC(11,2)` | Saldo obligatorio desde `0.00` hasta `999999999.99`. La restricción `ck_accounts_balance` comprueba el rango. |
| `currency` | `VARCHAR(3)` | La restricción `ck_accounts_currency` admite únicamente `XTS`. |
| `created_at` | `TIMESTAMPTZ` | Instante de creación obligatorio. |

El índice `idx_accounts_user_id` facilita las consultas por titular. El campo `user_id` admite varios registros con el mismo UUID. La entidad `Account` almacena este identificador directamente y la base garantiza la integridad referencial.

La cuenta comienza con `0.00` en `XTS`. `MonetaryRules` define el rango del saldo y valida los importes de [depósitos y retiros](08-deposits-and-withdrawals.md). Acepta valores positivos de hasta `100000000.00` con una escala máxima de dos. Por ejemplo, `1.20` es válido y `1.230` se rechaza. PostgreSQL redondea al convertir a `NUMERIC(11,2)`, por lo que esta comprobación se hace en Java antes de persistir. [Tipos numéricos de PostgreSQL 17](https://www.postgresql.org/docs/17/datatype-numeric.html)

## Contrato HTTP

| Endpoint | Entrada | Respuesta |
| --- | --- | --- |
| `POST /api/accounts` | Sesión autenticada y token CSRF vigente. Enviar sin cuerpo o con un objeto JSON vacío. | 201 con `id`, `currency` y `balance`. |
| `GET /api/accounts` | Sesión autenticada y parámetros opcionales `page` y `size`. | 200 con una página de cuentas propias. |
| `GET /api/accounts/{id}/balance` | Sesión autenticada y UUID de la cuenta. | 200 con `currency` y `balance`. |

Para las tres rutas, Spring Security proporciona el principal de la sesión. `UserIdentity` resuelve el UUID del usuario a partir del correo autenticado. `AccountService` crea la cuenta con este UUID y consulta saldos mediante `findByIdAndUserId`. La misma consulta cubre una cuenta inexistente y una cuenta de otro titular.

El registro de usuarios y las cuentas comparten el DTO `ApiError` en `com.nexuspay.common.dto`. Este cambio permite reutilizar el formato `code`, `message` y `fields` sin que el módulo de usuarios dependa de cuentas. Cada módulo mantiene sus propias reglas y excepciones.

| HTTP | Código | Motivo |
| --- | --- | --- |
| 400 | `INVALID_INPUT` | UUID inválido, parámetros de paginación inválidos o campos de negocio enviados al crear una cuenta. |
| 400 | `INVALID_BODY` | JSON ilegible o con propiedades duplicadas. |
| 401 | `AUTHENTICATION_REQUIRED` | Sesión ausente o inválida en la consulta, o en una creación con CSRF válido. |
| 403 | `INVALID_CSRF` | Token CSRF ausente o inválido al crear. Spring Security comprueba el token antes de autorizar la solicitud. |
| 404 | `ACCOUNT_NOT_FOUND` | Cuenta ajena o inexistente. Ambos casos devuelven el mensaje «Cuenta no encontrada». |
| 406 | Sin cuerpo | La creación requiere una [respuesta JSON aceptable](02-functional-requirements.md#formato-de-las-escrituras). |

## Listado de cuentas

`GET /api/accounts?page=0&size=20` devuelve la primera página. La consulta filtra por el UUID que `UserIdentity` obtiene del principal. La identidad se determina exclusivamente en el servidor. `AccountService` usa una transacción de solo lectura con aislamiento `REPEATABLE_READ` para que el contenido y el recuento compartan la misma instantánea.

```json
{
  "content": [
    {
      "id": "a3892acf-19b3-46f0-85e1-96516c63425a",
      "currency": "XTS",
      "balance": 12.50,
      "createdAt": "2026-12-25T20:00:00.123456Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true
}
```

El orden fijo es `created_at DESC, id DESC` según PostgreSQL. `createdAt` expresa un instante UTC. Los parámetros siguen la [validación del historial](10-movement-history.md#contrato-http). Cada uno admite una única secuencia de dígitos ASCII. `page` comienza en 0 y `size` admite de 1 a 100. El producto debe caber en un entero de 32 bits con signo. Los parámetros desconocidos, incluidos `userId` y `sort`, producen 400 con `INVALID_INPUT`.

Sin cuentas propias, la primera página tiene `content: []`, ambos totales en cero y `first` y `last` en `true`. Una página posterior al final conserva los totales y devuelve contenido vacío con `last: true`. El índice existente por titular facilita el filtro. PostgreSQL puede ordenar las filas del titular para resolver la página. Entre peticiones, una cuenta recién creada puede desplazar elementos.

## Ejemplo local

Inicia la aplicación con el [procedimiento de desarrollo local](06-user-authentication.md#prueba-local-con-curl). En otra terminal, ejecuta el siguiente bloque de zsh o Bash con `curl` y `jq`. El ejemplo registra un usuario ficticio, inicia sesión, solicita un token nuevo y crea dos cuentas. La consulta utiliza el identificador de la primera.

```sh
(
  set -e
  api=http://127.0.0.1:8080/api
  jar=$(mktemp)
  trap 'rm -f "$jar"' EXIT
  email="account-$(uuidgen)@example.test"
  password='simulated-password-123'

  request() {
    curl -fsS -b "$jar" -c "$jar" "$@"
  }
  csrf() {
    request "$api/auth/csrf" | jq -er '.token'
  }

  token=$(csrf)
  request "$api/users" -H "X-CSRF-TOKEN: $token" -H 'Content-Type: application/json' \
    --data "$(jq -nc --arg email "$email" --arg password "$password" '{$email, $password}')"
  request "$api/auth/login" -H "X-CSRF-TOKEN: $token" \
    --data-urlencode "email=$email" --data-urlencode "password=$password"

  token=$(csrf)
  first=$(request -X POST "$api/accounts" -H "X-CSRF-TOKEN: $token")
  echo "$first"
  id=$(echo "$first" | jq -er '.id')
  request -X POST "$api/accounts" -H "X-CSRF-TOKEN: $token"
  request "$api/accounts?page=0&size=20"
  request "$api/accounts/$id/balance"
  request -X POST "$api/auth/logout" -H "X-CSRF-TOKEN: $token"
)
```

Las dos creaciones devuelven HTTP 201 con UUID distintos. La consulta devuelve HTTP 200 y el cuerpo `{"currency":"XTS","balance":0.00}`. Para comprobar las restricciones en una base temporal ejecuta `./mvnw clean verify` con Docker activo.

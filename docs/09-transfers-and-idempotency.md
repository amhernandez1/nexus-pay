# Transferencias e idempotencia

El módulo `transaction` implementa RF-08 y RF-09. El usuario autenticado debe ser titular del origen. El destino puede pertenecer a otro usuario. El resultado incluye únicamente el saldo del origen en el momento de la transferencia.

## Contrato HTTP

`POST /api/transactions/transfers` requiere la cookie de sesión, un token CSRF vigente, `Content-Type: application/json` y una única cabecera `Idempotency-Key`.

La clave distingue mayúsculas y minúsculas. Admite entre 1 y 128 caracteres ASCII, limitados a letras, dígitos, punto, guion, guion bajo y dos puntos. Cada usuario dispone de su propio conjunto de claves. Las claves confirmadas se conservan durante la vida de los datos del MVP.

El cuerpo contiene dos UUID distintos y un importe positivo de hasta `100000000.00` en `XTS`. Se valida primero la escala original y después se normaliza a dos decimales. `10`, `10.0` y `10.00` son equivalentes. `10.000` se rechaza.

```json
{
  "sourceAccountId": "1b8d08b5-caf0-4cd2-a588-e529af561d88",
  "targetAccountId": "509f7910-bf05-4d70-9079-7963bc0cb1b2",
  "amount": 10.00
}
```

Una transferencia confirmada y su repetición válida devuelven HTTP 201 con el mismo cuerpo. El ejemplo parte de un saldo de `100.00` en la cuenta de origen.

```json
{
  "transferId": "c9a334b4-3cc9-4d4f-aa45-1dbfc55bcf09",
  "sourceAccountId": "1b8d08b5-caf0-4cd2-a588-e529af561d88",
  "targetAccountId": "509f7910-bf05-4d70-9079-7963bc0cb1b2",
  "amount": 10.00,
  "currency": "XTS",
  "createdAt": "2026-12-25T21:30:00.123456Z",
  "resultingBalance": 90.00
}
```

| HTTP | Código | Motivo |
| --- | --- | --- |
| 400 | `INVALID_INPUT` | Clave ausente, repetida o inválida, campos obligatorios ausentes, cuentas iguales o importe fuera de los límites. |
| 400 | `INVALID_BODY` | JSON ilegible, propiedades duplicadas o tipos incompatibles. |
| 401 | `AUTHENTICATION_REQUIRED` | Sesión ausente con CSRF válido. |
| 403 | `INVALID_CSRF` | Token ausente o inválido. |
| 404 | `ACCOUNT_NOT_FOUND` | Origen ajeno o inexistente, o destino inexistente. Los tres casos devuelven el mismo mensaje. |
| 406 | Sin cuerpo | `Accept` excluye JSON o es inválida. El rechazo precede a la reserva y a la consulta de una clave previa. |
| 409 | `INSUFFICIENT_FUNDS` | Saldo insuficiente en el origen. |
| 409 | `BALANCE_LIMIT_EXCEEDED` | El saldo del destino superaría `999999999.99`. |
| 409 | `IDEMPOTENCY_CONFLICT` | La clave ya identifica una transferencia con otro origen, destino o importe normalizado. |

## Orden de ejecución

Antes de invocar el servicio, MVC negocia la respuesta y Jackson valida el cuerpo según el [contrato de escrituras](02-functional-requirements.md#formato-de-las-escrituras). Una clave ya confirmada conserva su resultado si un reintento falla en este paso.

1. `TransactionService.transfer` abre una transacción con aislamiento `READ COMMITTED`. Valida la solicitud, obtiene el UUID del usuario mediante `UserIdentity` y genera un UUID candidato para la transferencia.
2. `TransferRepository.reserve` ejecuta `INSERT ... ON CONFLICT (user_id, idempotency_key) DO NOTHING`. Si otra transacción está reservando la misma clave, PostgreSQL espera su desenlace. La reserva contiene los UUID de las cuentas como datos de la solicitud, sin claves foráneas a `accounts`. [Aislamiento en PostgreSQL 17](https://www.postgresql.org/docs/17/transaction-iso.html)
3. Si la inserción devuelve cero filas, una consulta nueva compara ambos UUID y el importe normalizado. Una coincidencia recupera el resultado de `transfers`, incluido el saldo original. Una diferencia produce 409. Ambas ramas terminan sin bloquear cuentas.
4. Si la reserva se insertó, `AccountService.transfer` solicita ambas filas con `PESSIMISTIC_WRITE` en una sola consulta ordenada por UUID ascendente. PostgreSQL determina el orden independientemente del sentido de la transferencia. Bajo el bloqueo se comprueban la existencia de las cuentas, la titularidad del origen y los límites de saldo. [Bloqueos explícitos de PostgreSQL 17](https://www.postgresql.org/docs/17/explicit-locking.html)
5. El módulo `account` debita el origen y acredita el destino. `transaction` registra la transferencia y los movimientos `TRANSFER_OUT` y `TRANSFER_IN`. Ambos usan el mismo identificador de transferencia, importe, moneda y fecha.
6. La transacción confirma todas las escrituras juntas. La referencia de la reserva al resultado se verifica al confirmar. Un fallo revierte los dos saldos, la transferencia, los movimientos y la reserva. El cliente puede volver a usar esa clave. [Restricciones diferibles de PostgreSQL 17](https://www.postgresql.org/docs/17/sql-createtable.html)

## Esquema

La [migración V4](../src/main/resources/db/migration/V4__create_transfers_and_idempotency.sql) amplía el esquema anterior.

| Tabla | Datos y restricciones |
| --- | --- |
| `transfers` | UUID, origen y destino distintos con referencias a `accounts`, importe `NUMERIC(11,2)`, moneda `XTS`, instante UTC y `source_balance` para reproducir la respuesta. |
| `movements` | `type` pasa a `VARCHAR(12)`. La referencia `transfer_id` es obligatoria para los dos tipos de transferencia y nula para depósitos y retiros. La unicidad de `(transfer_id, type)` impide duplicar un sentido. |
| `idempotency_keys` | Clave primaria `(user_id, idempotency_key)`, comparación sensible a mayúsculas mediante intercalación `C`, UUID de origen y destino, importe normalizado y referencia única y obligatoria a la transferencia. |

La clave foránea `fk_idempotency_transfer` es `DEFERRABLE INITIALLY DEFERRED`. Permite reservar el UUID antes de insertar la transferencia y rechaza la confirmación si falta el resultado.

## Ejemplo reproducible con curl

Inicia el servidor siguiendo el [procedimiento de desarrollo local](06-user-authentication.md#prueba-local-con-curl). En otra terminal, ejecuta este bloque con zsh o Bash, `curl` y `jq`. Crea un usuario ficticio y dos cuentas nuevas. El primer depósito deja `100.00` en el origen. La transferencia de `10` devuelve `90.00`. Un depósito posterior de `5.00` permite comprobar que la repetición devuelve el resultado original aunque el saldo actual sea `95.00`.

```sh
(
  set -e
  api=http://127.0.0.1:8080/api
  jar=$(mktemp)
  trap 'rm -f "$jar"' EXIT
  email="transfer-$(uuidgen)@example.test"
  password='simulated-password-123'
  key="transfer:$(uuidgen)"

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
  source_id=$(request -X POST "$api/accounts" -H "X-CSRF-TOKEN: $token" | jq -er '.id')
  target_id=$(request -X POST "$api/accounts" -H "X-CSRF-TOKEN: $token" | jq -er '.id')

  deposit() {
    request "$api/transactions/deposits" -H "X-CSRF-TOKEN: $token" -H 'Content-Type: application/json' \
      --data "$(printf '{"accountId":"%s","amount":%s}' "$source_id" "$1")" >/dev/null
  }
  transfer() {
    curl -sS -b "$jar" -c "$jar" "$api/transactions/transfers" \
      -H "X-CSRF-TOKEN: $token" -H "Idempotency-Key: $key" -H 'Content-Type: application/json' \
      --data "$(printf '{"sourceAccountId":"%s","targetAccountId":"%s","amount":%s}' "$source_id" "$target_id" "$1")" \
      -w '\nHTTP %{http_code}\n'
  }

  deposit 100.00
  original=$(transfer 10)
  printf '%s\n' "$original"
  deposit 5.00
  replay=$(transfer 10.00)
  printf '%s\n' "$replay"
  test "$original" = "$replay"
  transfer 11.00
  request "$api/accounts/$source_id/balance" -w '\nHTTP %{http_code}\n'
  request "$api/accounts/$target_id/balance" -w '\nHTTP %{http_code}\n'
  request -X POST "$api/auth/logout" -H "X-CSRF-TOKEN: $token"
)
```

Las dos primeras transferencias devuelven el mismo HTTP 201. La tercera devuelve HTTP 409 con `IDEMPOTENCY_CONFLICT`. Los saldos finales son `95.00` y `10.00`.

## Pruebas

Ejecuta `./mvnw clean verify` con Docker activo. Las pruebas de concurrencia usan sesiones independientes y observan `pg_locks` antes de liberar una fila retenida por una tercera transacción. Las pruebas de reversión fuerzan las escrituras antes de provocar el fallo. La prueba de reinicio cierra Spring Boot y lo vuelve a iniciar sobre el mismo PostgreSQL de Testcontainers.

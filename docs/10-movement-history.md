# Historial de movimientos

El módulo `transaction` implementa RF-10 mediante `GET /api/accounts/{id}/movements`. El identificador de la cuenta es un UUID. Spring Security obtiene el principal de la sesión y `AccountService` comprueba la titularidad antes de consultar los movimientos. La lectura requiere la cookie de sesión y admite únicamente los parámetros `page` y `size`.

## Contrato HTTP

| Parámetro | Predeterminado | Valores admitidos |
| --- | ---: | --- |
| `page` | 0 | Entero decimal desde cero. El desplazamiento `page × size` debe caber en un entero de 32 bits con signo, hasta `2147483647`. |
| `size` | 20 | Entero decimal entre 1 y 100, inclusive. |

El [listado de cuentas](07-accounts.md#listado-de-cuentas) comparte esta validación de parámetros. Los parámetros son opcionales. Si se envían, deben contener solo dígitos ASCII y aparecer una sola vez. El orden fijo es `created_at DESC, id DESC`. El UUID resuelve empates de fecha según el orden de PostgreSQL.

Ejemplo de respuesta HTTP 200 para la primera página de un historial con tres movimientos.

```json
{
  "content": [
    {
      "movementId": "7440d682-7a4d-4c66-8462-dda9690a02cc",
      "type": "TRANSFER_OUT",
      "amount": 30.00,
      "currency": "XTS",
      "createdAt": "2026-12-25T21:30:00.123456Z",
      "transferId": "c9a334b4-3cc9-4d4f-aa45-1dbfc55bcf09",
      "direction": "DEBIT"
    },
    {
      "movementId": "7de78730-2e79-42ee-b736-1f3b267a3e16",
      "type": "WITHDRAWAL",
      "amount": 15.00,
      "currency": "XTS",
      "createdAt": "2026-12-25T21:29:00.123456Z",
      "direction": "DEBIT"
    }
  ],
  "page": 0,
  "size": 2,
  "totalElements": 3,
  "totalPages": 2,
  "first": true,
  "last": false
}
```

El importe siempre es positivo. `CREDIT` suma al saldo y `DEBIT` resta. Solo los movimientos de transferencia incluyen `transferId`. Ambas cuentas reciben movimientos con identificadores propios y el mismo identificador de transferencia.

| Tipo | Sentido |
| --- | --- |
| `DEPOSIT` | `CREDIT` |
| `WITHDRAWAL` | `DEBIT` |
| `TRANSFER_IN` | `CREDIT` |
| `TRANSFER_OUT` | `DEBIT` |

La página conserva el tamaño solicitado aunque contenga menos elementos. `first` indica que el índice es cero. `last` indica que no hay una página posterior con datos. Una cuenta nueva devuelve HTTP 200 con `content: []`, ambos totales en cero y `first` y `last` en `true` para la página cero. Una página posterior al total devuelve HTTP 200 con contenido vacío, los totales reales y `last: true`.

| HTTP | Código | Motivo |
| --- | --- | --- |
| 400 | `INVALID_INPUT` | UUID inválido, parámetro vacío, repetido, fuera del rango o no numérico. También se rechaza `sort` y cualquier otro parámetro. |
| 401 | `AUTHENTICATION_REQUIRED` | Sesión ausente o inválida. |
| 404 | `ACCOUNT_NOT_FOUND` | Cuenta inexistente o ajena. Ambas devuelven el mismo cuerpo. |
| 500 | `INTERNAL_ERROR` | Error interno con mensaje genérico. |

## Lectura y límites

`MovementHistoryService` usa una transacción de solo lectura con aislamiento `REPEATABLE_READ`. La comprobación de titularidad, la página y el recuento comparten una instantánea de datos confirmados dentro de la petición. Spring Data JPA solicita únicamente la página y calcula el total mediante un recuento cuando lo necesita. [Aislamiento de PostgreSQL 17](https://www.postgresql.org/docs/17/transaction-iso.html) · [Paginación de Spring Data JPA](https://docs.spring.io/spring-data/jpa/reference/repositories/query-methods-details.html)

El índice `idx_movements_account_created_id` de V3 coincide con el filtro por cuenta y el orden fijo. PostgreSQL elige el plan según el volumen y la distribución de datos. El coste de recorrer filas aumenta con el desplazamiento. [Índices y ordenación en PostgreSQL](https://www.postgresql.org/docs/17/indexes-ordering.html)

Cada petición usa su propia instantánea. Si se confirman movimientos entre dos consultas, los elementos pueden cambiar de página. La garantía de recorrer todos los movimientos una sola vez presupone un conjunto estable y el mismo tamaño de página durante el recorrido.

## Flujo completo con curl

Inicia la aplicación con el [procedimiento de desarrollo local](06-user-authentication.md#prueba-local-con-curl). Ejecuta este bloque en otra terminal con zsh o Bash, `curl`, `jq` y `uuidgen`. Crea dos usuarios ficticios con sesiones independientes. El origen recibe `100.00`, retira `15.00` y transfiere `30.00` al destino. Se repite la transferencia con la misma clave y se comprueba la conciliación de cada saldo.

```sh
(
  set -e
  api=${NEXUS_PAY_API:-http://127.0.0.1:8080/api}
  jar_a=$(mktemp)
  jar_b=$(mktemp)
  trap 'rm -f "$jar_a" "$jar_b"' EXIT
  password='simulated-password-123'
  key="history:$(uuidgen)"

  request() {
    local cookies=$1
    shift
    curl -fsS -b "$cookies" -c "$cookies" "$@"
  }
  login() {
    email="history-$(uuidgen)@example.test"
    token=$(request "$1" "$api/auth/csrf" | jq -er '.token')
    request "$1" "$api/users" -H "X-CSRF-TOKEN: $token" -H 'Content-Type: application/json' \
      --data "$(jq -nc --arg email "$email" --arg password "$password" '{$email, $password}')" >/dev/null
    request "$1" "$api/auth/login" -H "X-CSRF-TOKEN: $token" \
      --data-urlencode "email=$email" --data-urlencode "password=$password"
    request "$1" "$api/auth/csrf" | jq -er '.token'
  }

  token_a=$(login "$jar_a")
  token_b=$(login "$jar_b")
  a=$(request "$jar_a" -X POST "$api/accounts" -H "X-CSRF-TOKEN: $token_a" | jq -er '.id')
  b=$(request "$jar_b" -X POST "$api/accounts" -H "X-CSRF-TOKEN: $token_b" | jq -er '.id')
  request "$jar_a" "$api/transactions/deposits" -H "X-CSRF-TOKEN: $token_a" -H 'Content-Type: application/json' \
    --data "{\"accountId\":\"$a\",\"amount\":100.00}" >/dev/null
  request "$jar_a" "$api/transactions/withdrawals" -H "X-CSRF-TOKEN: $token_a" -H 'Content-Type: application/json' \
    --data "{\"accountId\":\"$a\",\"amount\":15.00}" >/dev/null

  transfer() {
    request "$jar_a" "$api/transactions/transfers" -H "X-CSRF-TOKEN: $token_a" \
      -H "Idempotency-Key: $key" -H 'Content-Type: application/json' \
      --data "{\"sourceAccountId\":\"$a\",\"targetAccountId\":\"$b\",\"amount\":$1}" -w '\nHTTP %{http_code}\n'
  }
  original=$(transfer 30.00)
  replay=$(transfer 30)
  test "$original" = "$replay"
  printf '%s\n' "$original"

  reconcile() {
    balance=$(request "$1" "$api/accounts/$2/balance" | jq -er '.balance')
    entries=$(request "$1" "$api/accounts/$2/movements")
    printf '%s\n' "$entries" | jq .
    printf '%s\n' "$entries" | jq -e --argjson balance "$balance" --argjson count "$3" '
      .totalElements == $count and
      ([.content[] | if .direction == "CREDIT" then .amount else -.amount end] | add) == $balance
    ' >/dev/null
    printf 'Saldo conciliado %s XTS\n' "$balance"
  }
  reconcile "$jar_a" "$a" 3
  reconcile "$jar_b" "$b" 1
  request "$jar_a" "$api/accounts/$a/movements?page=0&size=2" | jq .
  request "$jar_a" "$api/accounts/$a/movements?page=1&size=2" | jq .
  request "$jar_a" -X POST "$api/auth/logout" -H "X-CSRF-TOKEN: $token_a" -w 'Cierre A %{http_code}\n'
  request "$jar_b" -X POST "$api/auth/logout" -H "X-CSRF-TOKEN: $token_b" -w 'Cierre B %{http_code}\n'
)
```

El origen termina con `55.00` y tres movimientos. El destino termina con `30.00` y un movimiento. La repetición conserva el identificador original y ambas sesiones se cierran con HTTP 204. Para probar la paginación de 150 movimientos sobre una base aislada, ejecuta `./mvnw test -Dtest=MovementHistoryTests` con Docker activo.

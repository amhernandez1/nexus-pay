# Registro, identidad y autenticación

El módulo `user` implementa RF-01, RF-02 y la comprobación de sesión de RF-03. La migración [V1__create_users.sql](../src/main/resources/db/migration/V1__create_users.sql) define el esquema.

| Columna | Tipo | Responsabilidad |
| --- | --- | --- |
| `id` | `UUID` | Clave primaria generada por JPA. |
| `email` | `VARCHAR(254)` | Correo obligatorio con restricción única `uk_users_email`. |
| `password_hash` | `VARCHAR(60)` | Hash BCrypt con sal y factor de coste incluidos. |
| `created_at` | `TIMESTAMPTZ` | Instante de creación del usuario. |

El registro y el inicio de sesión aplican `trim()` y `toLowerCase(Locale.ROOT)` al correo. El registro valida el formato y la longitud después de normalizarlo. PostgreSQL resuelve los registros simultáneos mediante la restricción única. El servicio traduce la violación de `uk_users_email` a HTTP 409.

La política propuesta para este bloque exige al menos 12 caracteres Unicode, un máximo de 72 bytes UTF-8 y algún carácter distinto de espacio en blanco. Se preservan los espacios y las mayúsculas de la contraseña. El límite de bytes se comprueba también durante el inicio de sesión.

## Contrato HTTP

| Método y ruta | Entrada | Respuesta |
| --- | --- | --- |
| `GET /api/auth/csrf` | Pública. Conservar la cookie recibida. | 200 con `headerName`, `parameterName` y `token`. |
| `POST /api/users` | JSON con `email` y `password`, cookie y token CSRF. | 201 con `id` y `email` normalizado. |
| `POST /api/auth/login` | Formulario `application/x-www-form-urlencoded` con `email` y `password`, cookie y token CSRF. | 200 sin cuerpo y cookie de sesión renovada. |
| `GET /api/users/me` | Cookie de sesión autenticada. | 200 con `id` y `email` del usuario de la sesión. |
| `POST /api/auth/logout` | Cookie y token CSRF vigente. | 204 sin cuerpo, sesión invalidada y cookie eliminada. |
| `GET /api/demo` y `GET /api/demo/info` | Públicas. | 200 con el saludo y la información educativa, respectivamente. |

El registro crea la identidad. Para autenticarla, Spring Security consulta `UserService` por correo y compara la contraseña con el hash mediante BCrypt. Si la comparación es correcta, cambia el identificador de sesión y conserva la identidad en el contexto de seguridad. El servidor invalida la sesión después de 30 minutos de inactividad o al cerrar sesión.

Cada POST requiere el token CSRF asociado a la cookie. Envíalo en la cabecera indicada por `headerName`, normalmente `X-CSRF-TOKEN`. Spring Security invalida el token al iniciar y cerrar sesión. Solicita uno nuevo antes del siguiente POST.

Los errores JSON contienen `code` y `message`. Cuando corresponde, `fields` identifica los campos inválidos. Las respuestas excluyen los valores rechazados. El registro aplica el [contrato de escrituras JSON](02-functional-requirements.md#formato-de-las-escrituras).

| HTTP | Código | Motivo |
| --- | --- | --- |
| 400 | `INVALID_INPUT`, `INVALID_BODY`, `INVALID_LOGIN` | Campos inválidos, JSON ilegible o con propiedades duplicadas, o parámetros de inicio de sesión en la URL. |
| 401 | `INVALID_CREDENTIALS` | Mismo mensaje para correo desconocido y contraseña incorrecta. |
| 401 | `AUTHENTICATION_REQUIRED` | Acceso a la identidad sin sesión válida. |
| 403 | `INVALID_CSRF` | Token ausente, inválido o asociado a otra sesión. |
| 406 | Sin cuerpo | El registro requiere una respuesta JSON aceptable. |
| 409 | `EMAIL_ALREADY_REGISTERED` | Correo normalizado duplicado. |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Formato de entrada incorrecto. |
| 500 | `INTERNAL_ERROR` | Fallo interno con mensaje genérico. |

## Prueba local con curl

Por defecto, `JSESSIONID` usa `HttpOnly`, `SameSite=Lax` y `Secure`. Conserva `Secure` en HTTPS. Para probar por HTTP, limita la excepción a una ejecución local en `127.0.0.1`. Desde la raíz del proyecto, con el [entorno de persistencia](05-local-persistence.md) preparado, ejecuta en zsh o Bash.

```sh
docker compose up -d --wait postgres
(
  set -a
  . ./.env
  set +a
  SERVER_ADDRESS=127.0.0.1 SERVER_SERVLET_SESSION_COOKIE_SECURE=false ./mvnw spring-boot:run
)
```

En otra terminal, ejecuta el bloque con `curl` y `jq`. Crea un correo ficticio distinto en cada ejecución. La subshell conserva la cookie entre peticiones y elimina el archivo temporal al salir.

```sh
(
  set -e
  api=http://127.0.0.1:8080/api
  jar=$(mktemp)
  trap 'rm -f "$jar"' EXIT
  email="demo-$(uuidgen)@example.test"
  password='simulated-password-123'

  request() {
    curl -sS -b "$jar" -c "$jar" "$@"
  }
  csrf() {
    request "$api/auth/csrf" | jq -er '.token'
  }

  token=$(csrf)
  request -w '\nRegistro %{http_code}\n' "$api/users" \
    -H "X-CSRF-TOKEN: $token" -H 'Content-Type: application/json' \
    --data "$(jq -nc --arg email "$email" --arg password "$password" '{$email, $password}')"

  request -w 'Inicio de sesión %{http_code}\n' "$api/auth/login" \
    -H "X-CSRF-TOKEN: $token" --data-urlencode "email=$email" --data-urlencode "password=$password"

  request -w '\nIdentidad %{http_code}\n' "$api/users/me"
  token=$(csrf)
  request -w 'Cierre de sesión %{http_code}\n' -X POST "$api/auth/logout" -H "X-CSRF-TOKEN: $token"
  request -w '\nIdentidad tras el cierre %{http_code}\n' "$api/users/me"
)
```

Los estados esperados son 201, 200, 200, 204 y 401. Para ejecutar la suite automatizada con PostgreSQL aislado, usa `./mvnw clean verify` con Docker activo.

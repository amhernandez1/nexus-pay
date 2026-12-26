# Integración web de desarrollo con React y Vite

La interfaz de `frontend/` consume el backend local mediante rutas relativas bajo `/api`. El navegador conserva la sesión. La aplicación mantiene el token CSRF en memoria y utiliza la identidad devuelta por el servidor.

## Entorno local

El 26 de diciembre de 2026 se verificó una instalación independiente de Node.js **24.24.0** y npm **11.21.3** con React **19.3.1** y Vite **8.4.6**. Las instrucciones de inicio y verificación están en [frontend/README.md](../frontend/README.md).

## Proxy de desarrollo

Usar HTTPS en el origen del navegador con un certificado local de confianza válido para `localhost`. Mantener el backend en `127.0.0.1:8080` y el proxy en loopback. El navegador accede siempre a `https://localhost:5173`. Esta configuración permite conservar la cookie `Secure` y evita solicitudes entre orígenes desde React. Usar un certificado y una clave fuera del repositorio.

El archivo [vite.config.js](../frontend/vite.config.js) configura el servidor de desarrollo como en el siguiente ejemplo. La ruta completa se conserva, incluidas las consultas. El proxy reenvía `Cookie`, `Set-Cookie` y las cabeceras de la aplicación.

```js
import { readFileSync } from 'node:fs'
import { defineConfig } from 'vite'

export default defineConfig({
  server: {
    host: 'localhost',
    port: 5173,
    strictPort: true,
    https: {
      key: readFileSync(process.env.NEXUS_DEV_KEY_PATH),
      cert: readFileSync(process.env.NEXUS_DEV_CERT_PATH),
    },
    proxy: {
      '^/api(?:/|$)': { target: 'http://127.0.0.1:8080' },
    },
  },
})
```

Las variables contienen rutas a archivos locales. La [guía de HTTPS](../frontend/README.md#preparar-https-local) explica cómo preparar el certificado. Para arrancar Spring Boot, seguir la [guía de persistencia](05-local-persistence.md) con `SERVER_ADDRESS=127.0.0.1` y los valores predeterminados de cookies. La [verificación web](11-mvp-verification.md#verificación-de-la-interfaz-web--26-de-diciembre-de-2026) documenta la rotación de sesión y las escrituras desde WebKit.

## Sesión y CSRF

1. Enviar solicitudes con `fetch`, rutas relativas, `credentials: 'same-origin'` y `Accept: application/json`. El navegador gestiona `JSESSIONID` con `HttpOnly`, `Secure` y `SameSite=Lax`. Mantener credenciales e identificadores de sesión fuera de `localStorage`, `sessionStorage` y los registros. Vaciar los campos de contraseña al terminar el envío.
2. Al abrir la aplicación, consultar `GET /api/users/me`. Una respuesta 200 identifica al usuario. Un 401 indica que se necesita iniciar sesión. La sesión expira tras 30 minutos de inactividad.
3. Antes del primer POST, consultar `GET /api/auth/csrf`. Guardar `headerName` y `token` en memoria y enviar el token en la cabecera indicada en cada POST, incluido el registro.
4. Enviar el inicio de sesión como formulario con `URLSearchParams` y los campos `email` y `password`. Ante 200 sin cuerpo, el navegador recibe la cookie renovada. Descartar el token anterior, consultar otra vez `/api/auth/csrf` y cargar identidad y cuentas. Tras una recarga, recuperar el token desde el servidor.
5. Cerrar con `POST /api/auth/logout` y el token vigente. Ante 204, vaciar el estado de usuario, cuentas, historial, claves pendientes y CSRF. Antes de otra escritura, solicitar un token nuevo. Ante un 403 `INVALID_CSRF`, renovar el token y solicitar confirmación antes de reenviar una instrucción.

## Contratos que consume la interfaz

| Solicitud | Entrada | Éxito |
| --- | --- | --- |
| `GET /api/auth/csrf` | Sesión actual o nueva | 200 con `headerName`, `parameterName` y `token` |
| `POST /api/users` | JSON con correo y contraseña | 201 con `id` y `email` |
| `POST /api/auth/login` | Formulario URL codificado | 200 sin cuerpo |
| `GET /api/users/me` | Sesión autenticada | 200 con `id` y `email` |
| `POST /api/auth/logout` | Sesión y CSRF | 204 sin cuerpo |
| `GET /api/accounts` | `page` y `size` opcionales | 200 con página de cuentas propias |
| `POST /api/accounts` | Sin cuerpo o JSON vacío | 201 con `id`, `currency` y `balance` |
| `GET /api/accounts/{id}/balance` | UUID propio | 200 con `currency` y `balance` |
| `POST /api/transactions/deposits` y `/withdrawals` | JSON con `accountId` y `amount` | 201 con movimiento y saldo resultante |
| `POST /api/transactions/transfers` | JSON con `sourceAccountId`, `targetAccountId`, `amount` y cabecera `Idempotency-Key` | 201 con transferencia y saldo resultante original del origen |
| `GET /api/accounts/{id}/movements` | UUID propio y paginación opcional | 200 con página de movimientos |

Los GET paginados comparten `page=0`, `size=20` y máximo 100. Leer los metadatos de cada página. Tras una escritura, refrescar saldo e historial afectados. El saldo de una respuesta idempotente corresponde al momento de la confirmación. Tratar los importes como decimales con hasta dos posiciones, validar la entrada antes de enviarla y usar el saldo confirmado del servidor para la vista.

Leer el estado y el tipo de contenido antes de interpretar JSON. Los errores JSON incluyen `code`, `message` y, cuando corresponde, `fields`. El 406 puede llegar sin cuerpo. Distinguir 401 por credenciales incorrectas de 401 por sesión ausente. Mostrar el motivo de los conflictos 409 y conservar el identificador de incidencia de un 500 para el diagnóstico.

## Transferencias y respuestas perdidas

Generar una clave con `crypto.randomUUID()` por intención de transferencia. Conservar en memoria la clave y los datos exactos mientras se resuelve el resultado. Bloquear envíos simultáneos del mismo formulario. Si se pierde la respuesta, permitir una repetición explícita con la misma clave, usuario, origen, destino e importe. Un 409 `IDEMPOTENCY_CONFLICT` requiere revisar los datos. Crear una clave nueva solo para una instrucción nueva. Tras recargar la página y perder la clave, consultar el historial antes de decidir.

Para depósitos y retiros, ante un fallo de red revisar el saldo y los movimientos confirmados y solicitar una decisión del usuario. Estos flujos requieren envío explícito y carecen de reintentos automáticos. Consultar los contratos de [autenticación](06-user-authentication.md), [cuentas](07-accounts.md), [depósitos y retiros](08-deposits-and-withdrawals.md), [transferencias](09-transfers-and-idempotency.md) e [historial](10-movement-history.md).

## Estructura del frontend

```text
nexus-pay/
  src/                       Backend Spring Boot
  docs/                      Contratos y verificación
  frontend/
    package.json
    vite.config.js
    index.html
    src/
      main.jsx
      api/                   Cliente HTTP, sesión y CSRF en memoria
      pages/                 Acceso y área de usuario
      hooks/                 Consultas de cuentas, saldo e historial
      components/            Componentes reutilizables
      utils/                 Decimales y claves de transferencia
      styles/                Diseño y adaptación a cada pantalla
    tests/                   Contratos del cliente y flujos de sesión
```

La carpeta tiene su propio ciclo de desarrollo. La compilación de Maven sigue dedicada al backend.

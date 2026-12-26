# 2. Requerimientos funcionales

Los requerimientos describen el comportamiento observable de la API. Las restricciones del dominio se detallan en las [reglas de negocio](04-business-rules.md).

| ID | Requerimiento | Entradas y proceso | Resultado y criterios de aceptación |
| --- | --- | --- | --- |
| RF-01 | Registrar un usuario | Recibir correo y contraseña simulados. Validar el formato y la unicidad del correo. | Una solicitud válida crea un usuario y devuelve su identificador. Un correo inválido se rechaza con 400. Si dos solicitudes intentan registrar el mismo correo normalizado, se crea un único usuario y la otra solicitud recibe 409. La respuesta excluye la contraseña y su hash. |
| RF-02 | Iniciar sesión | Verificar el correo y la contraseña. | Las credenciales correctas habilitan el acceso a rutas protegidas. Las incorrectas devuelven 401 con el mismo mensaje para usuarios existentes e inexistentes. |
| RF-03 | Autorizar el acceso | Identificar al solicitante y verificar la titularidad de la cuenta consultada u operada. | Una solicitud a un recurso protegido sin credencial válida devuelve 401. Ante una cuenta ajena consultada o usada como origen, la API devuelve 404, igual que ante una cuenta inexistente. Conocer una cuenta de destino permite enviarle una transferencia válida, sin acceder a sus datos privados. |
| RF-04 | Crear una cuenta | Crear la cuenta para el usuario autenticado. El servidor determina la titularidad, la moneda y el saldo inicial. | La API devuelve el identificador de la cuenta, su moneda y un saldo de 0,00. La cuenta recién creada tiene un historial vacío. |
| RF-05 | Consultar el saldo | Buscar una cuenta propia por identificador. | La API devuelve la moneda y el saldo confirmado. Una consulta concurrente con una escritura solo puede observar un estado confirmado. |
| RF-06 | Depositar | Recibir una cuenta propia y un importe válido. Abonar el importe y registrar el movimiento. | Si el saldo era 100,00 y se depositan 25,00, queda en 125,00 y aparece un movimiento de depósito de 25,00. Un importe inválido devuelve 400. Si el saldo resultante supera el máximo, devuelve 409. En ambos casos se conservan el saldo y los movimientos. |
| RF-07 | Retirar | Recibir una cuenta propia y un importe válido. Verificar el saldo y registrar el débito. | Retirar un importe igual al saldo deja la cuenta en 0,00. Si el importe supera el saldo, la API devuelve 409 y conserva el saldo y el historial. |
| RF-08 | Transferir entre cuentas | Recibir una cuenta de origen propia, una cuenta de destino distinta, un importe válido y una clave de idempotencia. | Una transferencia de 30,00 desde una cuenta con 100,00 hacia otra con 20,00 deja saldos de 70,00 y 50,00. Se registra un movimiento por cuenta, ambos vinculados a la misma transferencia. La respuesta 201 incluye el identificador de transferencia, las cuentas, el importe, la moneda, la fecha y el saldo resultante del origen. Si faltan fondos o el destino supera el límite de saldo, devuelve 409 sin cambios. Un origen ajeno o inexistente y un destino inexistente devuelven 404. Las cuentas iguales y los importes inválidos devuelven 400. |
| RF-09 | Reintentar una transferencia | Buscar la clave en el ámbito del usuario y comparar la cuenta de origen, la de destino y el importe normalizado. | Si la solicitud coincide con una transferencia confirmada, la API devuelve HTTP 201 con el resultado original, incluso si el saldo ha cambiado desde entonces. Los saldos y movimientos actuales se conservan. Si la solicitud difiere, devuelve 409 sin cambios. La cabecera `Idempotency-Key` ausente o inválida devuelve 400. Dos solicitudes válidas y simultáneas con igual clave y contenido producen una sola transferencia confirmada. |
| RF-10 | Consultar el historial | `GET /api/accounts/{id}/movements` recibe una cuenta propia y los parámetros opcionales `page` y `size`. Ordena los movimientos confirmados por fecha y UUID descendentes. | HTTP 200 devuelve `content`, `page`, `size`, `totalElements`, `totalPages`, `first` y `last`. Cada registro incluye `movementId`, `type`, `amount`, `currency`, `createdAt` y `direction`. Solo las transferencias incluyen `transferId`. Una cuenta vacía o una página posterior a la última devuelve contenido vacío. Los parámetros inválidos devuelven 400. |
| RF-11 | Listar cuentas propias | `GET /api/accounts` resuelve la identidad desde la sesión y admite `page` y `size`. Ordena por `createdAt` e `id` descendentes. | HTTP 200 devuelve una página con `id`, `currency`, `balance` y `createdAt` por cuenta. El contenido y los totales incluyen solo las cuentas del titular. Un usuario sin cuentas devuelve una página vacía. Una sesión ausente devuelve 401 y los parámetros inválidos devuelven 400. |

## Criterios transversales

- Cada operación monetaria confirmada devuelve un identificador que permite localizar su efecto en el historial.
- Los depósitos y retiros representan entradas y salidas de dinero simulado. Las transferencias corresponden a movimientos entre cuentas registradas en Nexus Pay.
- Los errores de entrada identifican el campo inválido cuando corresponda. Los de autorización aplican las respuestas establecidas en RF-03.
- La paginación usa índice de página desde cero, 20 elementos por defecto y un máximo de 100 por página para cuentas e historial. El desplazamiento `page × size` admite hasta `2147483647` filas. Con un historial estable y el mismo tamaño de página, recorrer sus páginas devuelve cada movimiento una vez y en el orden definido. El [listado de cuentas](07-accounts.md#listado-de-cuentas) comparte estas reglas. El [contrato del historial](10-movement-history.md) detalla la validación y los ejemplos.

## Formato de las escrituras

Registro, creación de cuentas, depósitos, retiros y transferencias producen `application/json`. Spring Security comprueba primero CSRF y acceso. En los POST protegidos, un token ausente o inválido produce 403. Con CSRF válido y sin autenticación se aplica el 401 de RF-03. Las respuestas de éxito de inicio y cierre de sesión carecen de cuerpo y conservan 200 y 204.

Spring MVC selecciona el formato de respuesta mediante `produces` antes de invocar al controlador. Para los POST de MVC, `JsonResponseConfiguration` usa el lector de `Accept` de Spring y evalúa la calidad del rango más específico compatible con JSON en UTF-8. La misma selección se aplica a los errores JSON. Un rechazo por `Accept` devuelve **406 sin cuerpo** antes de ejecutar la operación. El tipo del cuerpo enviado se declara por separado mediante `Content-Type`. [Negociación en Spring MVC](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/web/bind/annotation/RequestMapping.html) · [Precedencia de rangos en HTTP](https://www.rfc-editor.org/rfc/rfc9110.html#section-12.5.1)

| Cabecera `Accept` | Resultado con una solicitud válida |
| --- | --- |
| Omitida, `application/json`, `application/*` o `*/*` | 201 con JSON |
| `text/plain;q=1, application/json;q=0.1` | 201 con JSON |
| `*/*;q=0, application/*;q=0.5` | 201 con JSON |
| `application/json;q=0, */*;q=1` | 406 |
| `application/*;q=0, */*` o `text/plain` | 406 |
| `application/json;charset=UTF-16` | 406 |
| `application/json;charset=ISO-8859-1, application/json;q=0.5` | 201 con JSON en UTF-8 |

Jackson 3 rechaza nombres de propiedad repetidos en un mismo objeto, incluso con valores iguales o dentro de objetos anidados. Spring Boot configura el lector existente mediante `spring.jackson.read.strict-duplicate-detection=true`. La API responde 400 con `{"code":"INVALID_BODY","message":"El cuerpo de la solicitud no es válido."}`. Ninguno de estos rechazos escribe usuarios, cuentas, movimientos, transferencias o reservas.

**Límite de la garantía.** La negociación previa evita confirmar una escritura que se rechazaría por formato. Una caída de red después del commit puede impedir la entrega de la respuesta. En una transferencia, repetir exactamente la solicitud con la misma clave permite recuperar el resultado. Depósitos, retiros y creación de cuentas carecen de deduplicación. Antes de repetirlos ante una respuesta perdida, hay que verificar el estado confirmado.

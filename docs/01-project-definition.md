# 1. Definición del proyecto

**Autor y responsable del proyecto:** Anyelo Manuel Hernandez Gonzalez.

## Planteamiento del problema

Una API que simula operaciones financieras debe mantener saldos e historiales coherentes incluso cuando llegan solicitudes simultáneas, una transferencia se interrumpe o el cliente reintenta una petición cuya respuesta se perdió. Nexus Pay plantea estos problemas en un entorno local con datos y dinero simulados, donde es posible reproducir cada escenario y verificar su resultado.

## Justificación

Nexus Pay es un proyecto de portafolio para demostrar diseño REST, modelado relacional, control de acceso y manejo de transacciones. El alcance se limita a los flujos esenciales de una cuenta para que el trabajo sea abordable en sexto semestre y permita dedicar tiempo a probar los casos de error.

## Objetivos

**General.** Construir una API REST para registrar usuarios y gestionar cuentas, saldos y movimientos simulados.

**Específicos**

- Autenticar usuarios y limitar el acceso a cuentas y datos según su titularidad.
- Registrar depósitos, retiros y transferencias con importes de precisión decimal.
- Mantener la coherencia entre saldos e historial ante fallos, concurrencia y reintentos.
- Verificar el comportamiento con pruebas unitarias y de integración reproducibles.

## Alcance

El MVP incluye registro e inicio de sesión, creación y listado paginado de cuentas personales, consulta de saldos, depósitos, retiros, transferencias entre cuentas del sistema e historial paginado. Cada usuario puede consultar y operar sus propias cuentas y abonar a otra cuenta mediante su identificador.

Quedan fuera del MVP las integraciones con bancos y pasarelas, el dinero y los datos personales reales, los microservicios, la inteligencia artificial, las cuentas compartidas y la conversión entre monedas.

Una posible versión 2.0 podría evolucionar hacia microservicios si surgen necesidades que lo justifiquen o como ejercicio de aprendizaje. Una posible versión 3.0 podría incorporar infraestructura cloud, CI/CD, observabilidad y escalabilidad avanzada. Ambas versiones quedan fuera del alcance actual.

## Entradas, procesos y salidas

| Flujo | Entradas | Proceso | Salidas |
| --- | --- | --- | --- |
| Registro e inicio de sesión | Correo y contraseña simulados | Validar los datos, registrar al usuario o verificar las credenciales | Identificador del usuario o credencial de acceso, según el flujo |
| Creación de cuenta | Usuario autenticado | Asociar la cuenta con su titular e inicializar el saldo en cero | Identificador de cuenta, moneda y saldo inicial |
| Listado de cuentas | Sesión y parámetros de paginación | Resolver el titular y ordenar sus cuentas por fecha e identificador descendentes | Página de cuentas con saldos confirmados |
| Consulta de saldo | Identificador de cuenta y credencial | Verificar titularidad y consultar el saldo confirmado | Saldo y moneda |
| Depósito o retiro | Identificador de cuenta, importe y credencial | Validar titularidad e importe, comprobar fondos en retiros y registrar el movimiento | Identificador de operación y saldo resultante |
| Transferencia | Cuenta de origen, cuenta de destino, importe, clave de idempotencia y credencial | Validar la solicitud y ejecutar el débito, el crédito y los movimientos en una transacción | Identificador de transferencia y resultado registrado |
| Consulta de historial | Identificador de cuenta, parámetros de paginación y credencial | Verificar titularidad y ordenar los movimientos confirmados | Página de movimientos de la cuenta |

## Arquitectura y entorno

La versión 1.0 de Nexus Pay será una API REST de operaciones financieras simuladas con arquitectura de **monolito modular por capas**. Se ejecutará en una única aplicación Spring Boot sobre Java 25 LTS y utilizará una única base de datos PostgreSQL, cuyo esquema evoluciona con Flyway.

La organización priorizará la separación de responsabilidades, la mantenibilidad, el bajo acoplamiento y la integridad transaccional.

### DA-02. Organización por módulos de negocio

El código se organizará por funcionalidad (Package by Feature) dentro de la misma aplicación.

| Módulo | Responsabilidad |
| --- | --- |
| `user` | Registro, identidad y autenticación. |
| `account` | Creación de cuentas, titularidad, consulta de saldos y protección de las reglas de saldo. |
| `transaction` | Depósitos, retiros, transferencias e historial. Coordina cada operación monetaria dentro de una única transacción local. |

Cada módulo podrá contener paquetes `controller`, `service`, `repository`, `entity` y `dto` según sus necesidades. Los controladores recibirán solicitudes HTTP y validarán las entradas, los servicios coordinarán la lógica de negocio y los repositorios gestionarán la persistencia.

En una operación monetaria, `transaction` coordinará los cambios y `account` hará cumplir las reglas del saldo dentro de esa misma transacción. Los efectos sobre saldos e historial se confirmarán juntos, conforme a RNF-03.

### Entorno de desarrollo

Maven Wrapper fija la versión de Maven para compilar y ejecutar las pruebas. Docker Compose ejecuta PostgreSQL 17 en el entorno local. Spring Data JPA utiliza Hibernate y el controlador JDBC de PostgreSQL para la persistencia. Flyway gestiona las migraciones y Hibernate valida el esquema.

JUnit y Mockito cubren la lógica unitaria. Las pruebas de integración usan Testcontainers con PostgreSQL 17 y mantienen sus datos aislados del volumen local. Los comandos de ejecución se detallan en la [guía de persistencia local](05-local-persistence.md).

### Registro e identidad

El módulo `user` identifica a cada usuario por UUID y aplica la unicidad del correo normalizado según RN-01. Cada usuario puede tener varias cuentas personales según RN-02. El módulo `account` obtiene el UUID del titular mediante la interfaz `UserIdentity` de `user`.

Spring Security gestiona la autenticación mediante sesiones HTTP, cookies y protección CSRF. Las contraseñas se almacenan con BCrypt. La sesión expira tras 30 minutos de inactividad y el cierre de sesión la invalida. El [contrato del módulo user](06-user-authentication.md) detalla las rutas y los ejemplos de uso.

### Cuentas y precisión monetaria

El [listado de cuentas](07-accounts.md#listado-de-cuentas) permite descubrir los identificadores propios desde la sesión. La consulta de saldo por identificador sigue disponible para actualizar una cuenta concreta.

Cada cuenta tiene un único titular y comienza con saldo `0.00` en `XTS`, moneda de uso exclusivamente simulado. Los importes y saldos usan `BigDecimal` en Java y `NUMERIC(11,2)` en PostgreSQL. El saldo máximo es `999999999.99` y el límite por operación es `100000000.00`. La [guía del módulo account](07-accounts.md) describe la titularidad, el esquema y los endpoints.

### Depósitos y retiros

`TransactionService` abre una transacción local por operación. `AccountService` participa en ella con propagación `MANDATORY` y adquiere un bloqueo `PESSIMISTIC_WRITE` sobre la cuenta del titular. Comprueba el saldo bajo el bloqueo y aplica el cambio. `transaction` registra un movimiento inmutable en la misma transacción. El saldo y el movimiento se confirman o revierten juntos. La [guía de depósitos y retiros](08-deposits-and-withdrawals.md) detalla el contrato y las pruebas.

### Transferencias e idempotencia

El módulo `transaction` reserva la clave de idempotencia por usuario antes de solicitar bloqueos sobre cuentas. `account` adquiere ambos bloqueos `PESSIMISTIC_WRITE` por UUID ascendente y comprueba la titularidad del origen, los fondos y el límite del destino. Una sola transacción confirma ambos saldos, la transferencia, sus dos movimientos y la clave. Las claves de transferencias confirmadas se conservan durante la vida de los datos del MVP. El [contrato de transferencias](09-transfers-and-idempotency.md) explica los reintentos y el resultado original.

### Historial de movimientos

`transaction` consulta los movimientos confirmados de una cuenta tras verificar la titularidad con `account`. La [consulta paginada del historial](10-movement-history.md) devuelve hasta 100 movimientos por página, con fecha e identificador en orden descendente. La lectura usa una instantánea consistente por petición.

## Criterios de aceptación del proyecto

- Un usuario registrado puede autenticarse, crear una cuenta y completar los flujos de dinero simulado definidos en los [requerimientos funcionales](02-functional-requirements.md).
- La suite automatizada verifica los permisos, la precisión monetaria, los fondos insuficientes, la reversión de transacciones y el efecto único de un reintento.
- El esquema se puede recrear en PostgreSQL a partir de las migraciones versionadas y el proyecto se puede verificar con Maven Wrapper.


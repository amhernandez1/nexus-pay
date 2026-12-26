# Nexus Pay

![Identidad visual de Nexus Pay](docs/assets/identidad/nexus-pay.png)

<p align="center">
  <img src="docs/assets/identidad/java.png" alt="Java 25" height="26">
  <img src="docs/assets/identidad/spring.png" alt="Spring Boot 4.2.0" height="26">
  <img src="docs/assets/identidad/tomcat.png" alt="Tomcat 11.0.30" height="26">
  <img src="docs/assets/identidad/postgres.png" alt="PostgreSQL 17" height="26">
  <img src="docs/assets/identidad/pgjdbc.png" alt="pgJDBC 42.7.15" height="26">
  <img src="docs/assets/identidad/react.png" alt="React 19.3.1" height="26">
  <img src="docs/assets/identidad/vite.png" alt="Vite 8.4.6" height="26">
</p>

**Fintech Full Stack · Monolito modular por capas · Colombia, 2026**

**v0.1.0** identifica la primera versión del repositorio de este MVP académico, verificado localmente. La compilación del backend conserva la versión `0.0.1-SNAPSHOT` y el objetivo del MVP es **1.0.0**.

> **Dinero simulado.** Todas las operaciones se expresan en XTS. Nexus Pay es un proyecto académico, experimental y de portafolio profesional. Su uso se limita a datos ficticios.

## ¿Qué ocurre si se pierde la respuesta de una transferencia?

Imagina que envías 30 XTS. La cuenta de origen ya refleja el débito, el destino recibió el abono y la base de datos confirmó la operación. Justo entonces se interrumpe la conexión. ¿Conviene volver a intentarlo?

Desde el navegador, una respuesta perdida se parece mucho a una operación fallida. Para distinguirlas, Nexus Pay conserva en PostgreSQL la relación entre una instrucción y su resultado. Si el usuario repite esa instrucción con la misma clave, puede recuperar el comprobante sin mover el dinero por segunda vez.

Ese detalle conecta la interfaz con problemas que aparecen en todo el sistema. ¿Qué saldo se comprueba cuando dos retiros llegan al mismo tiempo? ¿Qué ocurre si el abono falla después del débito? ¿Cómo se permite enviar dinero a otra persona sin revelar sus cuentas?

## Problema y propósito

Nexus Pay permite experimentar con esas preguntas a través de una aplicación completa. El propósito es seguir una decisión de ingeniería desde el formulario que la origina hasta la restricción SQL o la prueba que permite comprobarla.

El alcance se concentra en cuentas personales, movimientos y transferencias simuladas. Una sola aplicación Spring Boot coordina las operaciones sobre una base PostgreSQL. Así es posible estudiar la consistencia de los datos y reproducir los fallos en un entorno local.

[Explorar una transferencia](#decisiones-y-desafíos-técnicos) · [Ejecutar el proyecto](#instalación-y-ejecución-local) · [Consultar las pruebas](#estrategia-de-pruebas-y-resultados)

## Características principales

- **Identidad y acceso.** Registro con correo, inicio y cierre de sesión, perfil y recuperación de la identidad al recargar.
- **Cuentas personales.** Cada usuario puede crear varias cuentas con saldo inicial cero, copiar sus UUID y consultar el saldo de la cuenta seleccionada.
- **Operaciones.** Depósitos, retiros y transferencias entre cuentas propias o de otros usuarios. La interfaz muestra los datos antes de confirmar y presenta un comprobante al recibir el resultado.
- **Historial.** Movimientos recientes en el resumen y páginas de cinco registros en la vista de historial. Cada movimiento indica su sentido, importe y fecha.
- **Interfaz en español.** Navegación lateral en escritorio y barra inferior en pantallas pequeñas. Los estados de carga, los rechazos y los resultados inciertos se muestran junto a la acción correspondiente.

## Capturas de la aplicación

La vista de resumen reúne el saldo disponible, las cuentas propias y los movimientos recientes. En este recorrido, un depósito de 100,10 XTS, un retiro de 0,10 XTS y una transferencia de 30,01 XTS dejaron **69,99 XTS** en el origen y **30,01 XTS** en el destino.

![Resumen de Nexus Pay con dos cuentas y tres movimientos recientes](docs/assets/capturas/resumen.png)

<details>
<summary>Inicio de sesión, comprobante e historial móvil</summary>

### Inicio de sesión

![Formulario de acceso de Nexus Pay con indicación de dinero simulado](docs/assets/capturas/inicio-sesion.png)

### Comprobante de transferencia

![Comprobante con el importe transferido, las cuentas de prueba y el saldo resultante](docs/assets/capturas/comprobante-transferencia.png)

### Historial en pantalla pequeña

<p align="center">
  <img src="docs/assets/capturas/historial-movil.png" width="340" alt="Historial móvil con cinco movimientos y controles de paginación">
</p>

</details>

Las cuatro capturas proceden de la ejecución automatizada del 26 de diciembre de 2026 en WebKit con datos de prueba. El [catálogo de capturas](docs/assets/capturas/README.md) recoge su procedencia y las vistas pendientes.

## Stack tecnológico

| Capa | Tecnología | Función en Nexus Pay |
| --- | --- | --- |
| Interfaz | React y React DOM 19.3.1, JavaScript, CSS | Formularios, estado de sesión, navegación y presentación de resultados |
| Desarrollo web | Vite 8.4.6, plugin de React 6.4.0, Fetch API | Compilación y proxy HTTPS para las llamadas a la API |
| API | Java 25, Spring Boot 4.2.0, Tomcat 11.0.30, Spring MVC, Jackson 3.1.8 | Contratos HTTP, validación y serialización |
| Seguridad | Spring Security 7.2.0, BCrypt | Autenticación, sesiones y protección CSRF |
| Persistencia | PostgreSQL 17, Spring Data JPA, Hibernate 7.4.15.Final, pgJDBC 42.7.15 | Consultas, bloqueos y escrituras transaccionales |
| Entorno | Flyway 12.11.0, Docker Compose, Maven Wrapper 3.3.4 con Maven 3.10.2 | Evolución del esquema, persistencia local y compilación |
| Pruebas | JUnit, Mockito, Testcontainers, `node:test` | Lógica de dominio, contratos HTTP, base de datos y cliente web |

Las versiones se contrastaron con el [POM](pom.xml), el [archivo de bloqueo de npm](frontend/package-lock.json), la [configuración del Wrapper](.mvn/wrapper/maven-wrapper.properties) y el JAR disponible de la compilación local.

## Arquitectura del sistema

### Entorno full stack

El navegador accede a un único origen HTTPS. Vite sirve la interfaz y reenvía las rutas `/api` a Spring Boot. El backend y PostgreSQL escuchan en la interfaz local. El volumen de Docker conserva los datos entre arranques.

```mermaid
flowchart LR
    B["Navegador · React"] <-->|HTTPS localhost 5173| V["Vite · desarrollo"]
    V <-->|HTTP 127.0.0.1 8080| S["Spring Boot · API REST"]
    subgraph Docker["Docker Compose"]
        P[("PostgreSQL 17")] --- D[("postgres_data")]
    end
    S <-->|JDBC local 5433| P
    S -->|Flyway al iniciar| P
```

### Cómo viaja una consulta

Al cambiar de cuenta, React solicita el saldo y el historial. El servidor resuelve la identidad a partir de la sesión y comprueba la titularidad antes de devolver los datos.

```mermaid
sequenceDiagram
    participant R as React y Fetch
    participant V as Proxy de Vite
    participant S as Spring Boot
    participant P as PostgreSQL
    R->>V: GET /api/accounts/{id}/balance con cookie
    V->>S: Reenvía la petición
    S->>P: Resuelve identidad y busca cuenta por ID y titular
    P-->>S: Saldo confirmado
    S-->>V: 200 con moneda y saldo
    V-->>R: JSON de la cuenta seleccionada
```

### Un monolito organizado por negocio

La [decisión DA-02](docs/01-project-definition.md#da-02-organización-por-módulos-de-negocio) agrupa el código por funcionalidad. Dentro de cada módulo, los controladores reciben las solicitudes, los servicios coordinan el trabajo y los repositorios acceden a los datos.

```mermaid
flowchart TB
    subgraph App["Aplicación Spring Boot"]
        subgraph U["user"]
            UC["Identidad y seguridad"] --> US["UserService"]
            US --> UR["UserRepository"]
        end
        subgraph A["account"]
            AC["AccountController"] --> AS["AccountService"]
            AS --> AR["AccountRepository"]
        end
        subgraph T["transaction"]
            TC["Operaciones e historial"] --> TS["TransactionService y MovementHistoryService"]
            TS --> TR["TransferRepository y MovementRepository"]
        end
        TS -->|Reglas de saldo y titularidad| AS
        TS -->|UserIdentity| US
        AS -->|UserIdentity| US
    end
    UR --> DB[("PostgreSQL")]
    AR --> DB
    TR --> DB
```

La división importa cuando se transfiere dinero. `transaction` determina qué debe confirmarse junto. `account` protege el saldo y la titularidad. Ambos trabajan dentro de la misma transacción local.

## Organización del código fuente

```text
nexus-pay/
├── src/main/java/com/nexuspay/
│   ├── user/                 Registro, identidad y autenticación
│   ├── account/              Cuentas, titularidad y reglas monetarias
│   ├── transaction/          Operaciones, idempotencia e historial
│   ├── common/               Paginación, formato HTTP y diagnóstico
│   └── demo/                 Rutas educativas
├── src/main/resources/       Configuración y migraciones de Flyway
├── src/test/java/            Pruebas de dominio, persistencia y API
├── frontend/
│   ├── src/                  Páginas, componentes, API, hooks y estilos
│   └── tests/                Pruebas del cliente y los importes
├── docs/                     Contratos, decisiones, evidencias y recursos
├── compose.yaml              PostgreSQL local
└── pom.xml                   Compilación y dependencias de Java
```

Para seguir una transferencia de extremo a extremo, empieza en el [diálogo de confirmación](frontend/src/components/Operation.jsx), continúa por el [cliente HTTP](frontend/src/api/client.js) y llega al [servicio transaccional](src/main/java/com/nexuspay/transaction/service/TransactionService.java). La [prueba de reversión](src/test/java/com/nexuspay/transaction/TransactionRollbackTests.java) muestra qué ocurre cuando la confirmación falla.

## Modelo de datos

Las [cuatro migraciones](src/main/resources/db/migration/) construyen cinco tablas de negocio. V1 crea usuarios, V2 añade cuentas, V3 introduce movimientos y V4 incorpora transferencias, reservas de idempotencia y la referencia desde los movimientos. Flyway registra por separado su historial de migraciones.

```mermaid
erDiagram
    users ||--o{ accounts : posee
    users ||--o{ idempotency_keys : reserva
    accounts ||--o{ movements : registra
    accounts ||--o{ transfers : origina
    accounts ||--o{ transfers : recibe
    transfers o|--o{ movements : vincula
    transfers ||--o| idempotency_keys : respalda

    users {
        uuid id PK
        varchar email UK
        varchar password_hash
        timestamptz created_at
    }
    accounts {
        uuid id PK
        uuid user_id FK
        numeric balance
        varchar currency
        timestamptz created_at
    }
    movements {
        uuid id PK
        uuid account_id FK
        uuid transfer_id FK "Opcional"
        varchar type
        numeric amount
        varchar currency
        timestamptz created_at
    }
    transfers {
        uuid id PK
        uuid source_account_id FK
        uuid target_account_id FK
        numeric amount
        varchar currency
        timestamptz created_at
        numeric source_balance
    }
    idempotency_keys {
        uuid user_id PK, FK
        varchar idempotency_key PK
        uuid source_account_id
        uuid target_account_id
        numeric amount
        uuid transfer_id FK, UK
    }
```

El diagrama refleja las restricciones de la base. Una transferencia confirmada por la API tiene una reserva y dos movimientos, uno por cuenta. La unicidad de `(transfer_id, type)` impide repetir el mismo sentido. La presencia de ambos movimientos depende del servicio, como explica [H04](docs/11-mvp-verification.md#propuesta-de-integridad-relacional-para-h04).

La clave compuesta `(user_id, idempotency_key)` permite que dos usuarios usen el mismo valor de forma independiente. Los UUID de las cuentas se guardan en la reserva para comparar la solicitud original. Las referencias a las cuentas se validan en `transfers`.

## Documentación de la API REST

Todas las rutas de negocio usan el prefijo `/api`. El registro recibe JSON y el inicio de sesión recibe un formulario codificado. Cada POST requiere CSRF, incluso antes de iniciar sesión.

| Método y ruta | Resultado de éxito | Contrato |
| --- | --- | --- |
| `GET /api/auth/csrf` | 200 · Token y nombre de cabecera | [Sesión](docs/06-user-authentication.md) |
| `POST /api/users` | 201 · Identidad creada | [Registro](docs/06-user-authentication.md) |
| `POST /api/auth/login` | 200 · Sesión renovada | [Acceso](docs/06-user-authentication.md) |
| `GET /api/users/me` | 200 · Identidad autenticada | [Perfil](docs/06-user-authentication.md) |
| `POST /api/auth/logout` | 204 · Sesión invalidada | [Cierre](docs/06-user-authentication.md) |
| `POST /api/accounts` | 201 · Cuenta vacía en XTS | [Cuentas](docs/07-accounts.md) |
| `GET /api/accounts` | 200 · Página de cuentas propias | [Listado](docs/07-accounts.md#listado-de-cuentas) |
| `GET /api/accounts/{id}/balance` | 200 · Saldo y moneda | [Saldo](docs/07-accounts.md) |
| `POST /api/transactions/deposits` | 201 · Movimiento y saldo resultante | [Depósitos](docs/08-deposits-and-withdrawals.md) |
| `POST /api/transactions/withdrawals` | 201 · Movimiento y saldo resultante | [Retiros](docs/08-deposits-and-withdrawals.md) |
| `POST /api/transactions/transfers` | 201 · Transferencia y saldo original del origen | [Transferencias](docs/09-transfers-and-idempotency.md) |
| `GET /api/accounts/{id}/movements` | 200 · Historial paginado | [Movimientos](docs/10-movement-history.md) |

Los errores JSON incluyen `code`, `message` y, cuando procede, `fields`. El servidor devuelve el mismo 404 para una cuenta ajena o inexistente. Un 409 distingue conflictos como fondos insuficientes o una clave reutilizada con datos distintos. El 406 puede llegar sin cuerpo y el 500 incluye un identificador de diagnóstico en `X-Incident-Id`.

[Requisitos funcionales y formato HTTP](docs/02-functional-requirements.md) · [Requisitos no funcionales](docs/03-non-functional-requirements.md) · [Reglas de negocio](docs/04-business-rules.md) · [Integración web](docs/12-web-integration.md)

## Decisiones y desafíos técnicos

### Transferir una sola vez

La [transferencia](docs/09-transfers-and-idempotency.md) combina tres garantías. La atomicidad evita un débito sin abono. El bloqueo ordenado coordina operaciones simultáneas. La idempotencia permite recuperar una respuesta perdida.

```mermaid
sequenceDiagram
    participant R as React
    participant T as TransactionService
    participant K as TransferRepository
    participant A as AccountService
    participant P as PostgreSQL
    R->>T: POST /api/transactions/transfers con Idempotency-Key
    T->>T: Inicia transacción y valida la instrucción
    T->>K: Reserva la clave por usuario
    K->>P: INSERT con ON CONFLICT DO NOTHING
    alt Clave nueva
        T->>A: Solicita débito y crédito
        A->>P: Bloquea ambas filas por UUID ascendente
        A->>A: Comprueba titularidad, fondos y límite
        A-->>T: Saldo resultante del origen
        T->>K: Guarda el resultado de la transferencia
        K->>P: INSERT en transfers
        T->>P: Hibernate persiste saldos y dos movimientos
        T->>P: Confirma la transacción
        T-->>R: 201 con el comprobante
    else Clave ya confirmada
        T->>K: Compara origen, destino e importe
        K->>P: Consulta el resultado original
        alt Mismos datos
            T-->>R: 201 con el comprobante original
        else Datos diferentes
            T-->>R: 409 IDEMPOTENCY_CONFLICT
        end
    end
    Note over T,P: Un fallo antes de confirmar revierte todas las escrituras
```

**¿Por qué reservar primero?** La clave pertenece al usuario y a una intención concreta. Si dos solicitudes coinciden, PostgreSQL coordina la inserción mediante la clave primaria. La segunda espera el resultado de la primera. Con `READ COMMITTED`, una nueva consulta puede recuperar la transferencia ya confirmada sin volver a bloquear las cuentas.

**¿Por qué ordenar los bloqueos?** Si dos usuarios transfieren en sentidos opuestos, ambos necesitan las mismas filas. El [repositorio de cuentas](src/main/java/com/nexuspay/account/repository/AccountRepository.java) solicita `PESSIMISTIC_WRITE` por UUID ascendente en una sola consulta. Así se reduce el riesgo de espera circular. Los fondos se comprueban después de obtener el bloqueo.

**¿Qué pasa si falla el abono?** El [servicio de cuentas](src/main/java/com/nexuspay/account/service/AccountService.java) exige una transacción activa mediante `MANDATORY`. Si el destino supera el saldo máximo, el rollback revierte el débito y libera la reserva. El mismo límite transaccional cubre ambos saldos, el resultado, los dos movimientos y la clave.

**¿Qué saldo muestra un reintento?** Si una transferencia deja 90 XTS y luego se depositan 5 XTS, el comprobante original sigue mostrando 90 XTS. El resumen consulta el saldo actual de 95 XTS. El [repositorio JDBC](src/main/java/com/nexuspay/transaction/repository/TransferRepository.java) conserva el resultado en PostgreSQL, incluso tras reiniciar Spring Boot.

El navegador genera la clave con `crypto.randomUUID()` y conserva la instrucción en memoria. Una recarga pierde esa referencia. Ante una respuesta incierta, conviene consultar el historial antes de iniciar otra operación. Los depósitos, retiros y altas de cuentas carecen de deduplicación.

### Identidad, sesión y CSRF

Spring Security verifica la contraseña con BCrypt y cambia el identificador de sesión al autenticar. El navegador gestiona la cookie `JSESSIONID` con `HttpOnly`, `Secure` y `SameSite=Lax`. React conserva el token CSRF en memoria y usa la cabecera indicada por el servidor.

```mermaid
sequenceDiagram
    participant B as Navegador y React
    participant S as Spring Security
    participant U as UserService
    B->>S: GET /api/users/me
    alt Sesión vigente
        S->>U: Resuelve la identidad
        U-->>B: 200 con perfil
    else Sesión ausente
        S-->>B: 401 y formulario de acceso
        B->>S: GET /api/auth/csrf
        S-->>B: Cookie y token
        B->>S: POST /api/auth/login con formulario y CSRF
        S->>U: Consulta el usuario por correo
        U-->>S: Identidad y hash
        S->>S: Comprueba BCrypt
        alt Credenciales válidas
            S-->>B: 200 y cookie renovada
            B->>S: GET /api/auth/csrf
            S-->>B: Nuevo token
            B->>S: GET /api/users/me
            S-->>B: 200 con perfil
        else Credenciales incorrectas
            S-->>B: 401 INVALID_CREDENTIALS
        end
    end
    opt Cierre de sesión autenticada
        B->>S: POST /api/auth/logout con CSRF
        S-->>B: 204 e invalidación de sesión
        B->>B: Limpia el estado en memoria
    end
```

La sesión expira tras 30 minutos de inactividad. Si una escritura protegida recibe `403 INVALID_CSRF`, el cliente comprueba la identidad antes de renovar el token. Si la sesión sigue vigente, solicita una nueva confirmación. Un 401 en una ruta protegida devuelve al usuario al acceso. La [configuración de seguridad](src/main/java/com/nexuspay/user/security/SecurityConfiguration.java) y el [cliente web](frontend/src/api/client.js) muestran ambos extremos del flujo.

### Precisión, persistencia y lectura

**Importes exactos.** El frontend valida centésimas con `BigInt` y serializa el importe como literal decimal JSON. Java usa `BigDecimal` y PostgreSQL almacena `NUMERIC(11,2)`. La [regla monetaria](src/main/java/com/nexuspay/account/entity/MonetaryRules.java) rechaza `1.230` antes de que la base pueda redondearlo. El límite por operación es 100.000.000,00 XTS y el saldo máximo es 999.999.999,99 XTS.

**JPA y JDBC.** Hibernate detecta los cambios de saldo en entidades gestionadas. JDBC permite expresar directamente la reserva con `ON CONFLICT`. Ambos participan en la misma transacción. Flyway aplica las migraciones versionadas y Hibernate valida el esquema al arrancar.

**Páginas consistentes.** El listado de cuentas y el historial usan transacciones de solo lectura con `REPEATABLE_READ`. Cada petición comparte una instantánea para el contenido y el recuento. El orden por fecha y UUID descendentes resuelve empates. La API admite hasta 100 registros por página y usa 20 por defecto. El resumen obtiene el saldo del servidor.

## Instalación y ejecución local

Los comandos usan Bash o Zsh desde la raíz. Se requiere JDK 25, Docker con Compose, Node.js y npm en el `PATH`, además de un certificado de confianza para `localhost` y su clave privada fuera del proyecto. El entorno verificado utilizó Node.js 24.24.0 y npm 11.21.3. La [guía del frontend](frontend/README.md) explica cómo preparar el certificado y comprobar la confianza del navegador.

### 1. PostgreSQL y Spring Boot

Si es la primera ejecución, crea `.env` desde la plantilla y configura una contraseña local privada. Si ya existe el volumen, conserva sus valores de conexión.

```sh
cp -n .env.example .env
chmod 600 .env
```

Inicia Docker y ejecuta en la primera terminal.

```sh
docker compose up -d --wait postgres
(
  set -a
  . ./.env
  set +a
  SERVER_ADDRESS=127.0.0.1 ./mvnw spring-boot:run
)
```

Compose publica PostgreSQL en `127.0.0.1:5433` por defecto. Spring Boot escucha en `127.0.0.1:8080`. El [volumen de Compose](compose.yaml) conserva la base después de detener el servicio.

### 2. React y Vite

En una segunda terminal, comprueba las versiones y sustituye las rutas de ejemplo por las de tu certificado y tu clave.

```sh
node --version
npm --version
cd frontend
npm ci
export NEXUS_DEV_CERT_PATH="$HOME/.local/share/nexus-pay/localhost.crt"
export NEXUS_DEV_KEY_PATH="$HOME/.local/share/nexus-pay/localhost.key"
npm run dev
```

Abre [https://localhost:5173](https://localhost:5173). Registra una identidad ficticia, crea dos cuentas y copia el UUID de la destinataria. El [recorrido de ejemplo](frontend/README.md) permite reproducir los saldos de las capturas.

Para detener la aplicación, pulsa `Ctrl+C` en ambas terminales y ejecuta `docker compose stop postgres` desde la raíz. La [guía de persistencia](docs/05-local-persistence.md) detalla la configuración.

**Portabilidad pendiente.** En otro equipo hay que preparar la confianza TLS para el navegador elegido y ajustar las rutas de los certificados. La verificación local se realizó en macOS. Para Windows queda pendiente validar el flujo con `mvnw.cmd` y variables de entorno de PowerShell. También falta verificar el arranque completo en Linux con cachés vacías.

## Estrategia de pruebas y resultados

La [matriz de verificación](docs/11-mvp-verification.md) reúne los resultados y los casos que respaldan cada requisito. El 26 de diciembre de 2026, después de actualizar Tomcat y pgJDBC, pasaron **177 pruebas automatizadas**.

| Evidencia | Resultado |
| --- | --- |
| Backend · JUnit, Mockito y PostgreSQL de Testcontainers | 169 pruebas aprobadas en 17 clases |
| Frontend · `node:test` | 8 pruebas aprobadas |
| Requisitos de la API y reglas de negocio | 33 definidos, 31 demostrados y 2 parcialmente demostrados |
| Esquema de PostgreSQL | 4 migraciones SQL |

Las pruebas del backend cubren, entre otros casos, [retiros simultáneos](src/test/java/com/nexuspay/transaction/TransactionApiTests.java), [transferencias en sentidos opuestos](src/test/java/com/nexuspay/transaction/TransferApiTests.java) y [repetición después de reiniciar](src/test/java/com/nexuspay/transaction/TransferRestartTests.java). El frontend comprueba los [importes](frontend/tests/money.test.js) y el [comportamiento del cliente HTTP](frontend/tests/client.test.js).

Para repetir las suites, ejecuta desde la raíz con Docker activo.

```sh
./mvnw verify
npm --prefix frontend ci
npm --prefix frontend test
npm --prefix frontend run build
```

### Verificación automatizada en navegador

WebKit ejecutó el recorrido completo contra PostgreSQL 17.12 aislado. La prueba descartó una respuesta 201 y repitió la transferencia con la misma clave. Se confirmó un solo movimiento por cuenta. También se verificaron la renovación de CSRF, la expiración de sesión y cinco anchos de pantalla entre 320 y 1440 píxeles. Este recorrido y la compilación de producción se registran aparte de las 177 pruebas.

### Validación manual del 26 de diciembre de 2026

La prueba manual reunió **dos usuarios, tres cuentas y seis movimientos confirmados**. Después del registro y el inicio de sesión, cada usuario pudo consultar sus propias cuentas. Se probaron depósitos, retiros y transferencias entre cuentas propias y de distintos titulares. También se comprobó el rechazo de una operación por fondos insuficientes.

Al reiniciar los servicios, el historial y los saldos seguían disponibles. Las cuentas conservaban **500.000, 250.000 y 100.000 XTS**, con un total de **850.000 XTS**. El recorrido comunicado por el autor corresponde a un escenario distinto del que muestran las capturas.

## Limitaciones actuales

Nexus Pay es un MVP académico para estudiar operaciones simuladas. Las pruebas cubren el entorno local. Quedan pendientes una evaluación independiente de seguridad y la validación bajo carga de producción. El sistema no es apto para manejar dinero real.

| Hallazgo | Límite o revisión pendiente |
| --- | --- |
| RNF-06 · Seguridad | Se verificaron BCrypt, titularidad y exclusión de secretos en los flujos evaluados. Falta revisar exhaustivamente los registros de terceros. |
| RN-07 y H04 · Integridad | La API genera el par de movimientos. Una escritura directa en la base podría dejar un par incompleto. El refuerzo relacional requiere aprobación. |
| H05 · Concurrencia | Falta definir un plazo de espera de la aplicación y comprobar el bloqueador concreto en pruebas de mayor carga. |
| H09 · Acoplamiento | Los manejadores generales residen en `user` y el repositorio de transferencias usa DTO del contrato HTTP. |
| H10 · Paginación | Los desplazamientos grandes y los recuentos pueden ser costosos. Una inserción entre consultas puede cambiar la posición de los elementos. |
| H11 y H12 · Herramientas | Maven registró respuestas 401 al consultar metadatos de dos repositorios transitivos de Flyway. Mockito carga dinámicamente el agente de Byte Buddy. Ambos casos requieren revisión. |
| H13 · Demostración | La versión y el estado de `/api/demo/info` son ilustrativos. Para evaluar la disponibilidad se necesitan comprobaciones reales. |
| HTTPS local | WebKit aceptó el certificado de macOS y Chromium lo rechazó. Falta comprobar otros navegadores y dispositivos físicos. |

El [seguimiento técnico](docs/11-mvp-verification.md#prioridades-restantes-para-el-portafolio) documenta las propuestas pendientes y el cierre de H07 con Tomcat 11.0.30 y pgJDBC 42.7.15.

### Antes de publicar

Revisar el [archivo de exclusiones](.gitignore) y el contenido que se vaya a compartir. La revisión debe cubrir credenciales, archivos de entorno, certificados, claves, registros, copias de bases, datos personales y capturas. Conservar las migraciones, los manifiestos, el archivo de bloqueo de npm y los avisos de terceros. Verificar el arranque en otro equipo y repetir las suites antes de cerrar la versión objetivo.

## Posibles líneas de evolución

El despliegue en la nube, CI/CD y la observabilidad permitirían estudiar cómo se comportan las operaciones fuera del entorno local. Otra línea de trabajo sería explorar la gestión de presupuestos y la analítica financiera sobre datos simulados.

Una evolución selectiva hacia microservicios tendría sentido si aparece una necesidad concreta de separar despliegues o cargas. La pregunta de partida sería cómo conservar las garantías de una transferencia al cruzar ese límite. Todas estas líneas son propuestas futuras.

## Autor y derechos de propiedad

**Anyelo Manuel Hernandez Gonzalez**  
Ingeniería de Software  
Colombia — 2026

© 2026 Anyelo Manuel Hernandez Gonzalez. Todos los derechos reservados sobre los componentes propios protegibles.

Los componentes de terceros conservan sus propias licencias y atribuciones. El [aviso de derechos](COPYRIGHT.md) detalla el alcance de la reserva.

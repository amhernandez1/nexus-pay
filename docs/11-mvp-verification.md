# Verificación del MVP y seguimiento de la revisión técnica

**Nexus Pay · 25 de diciembre de 2026 · Operaciones simuladas en XTS**

Esta matriz actualiza el diagnóstico del informe del 25 de diciembre después de las correcciones H01, H02 y H03. Se conserva el informe original como referencia de los casos reproducidos antes de corregirlos.

## Verificación del listado de cuentas y cierre de H06

La ampliación incorpora RF-11 y extiende RNF-10 al listado de cuentas. La ejecución de `./mvnw clean verify` terminó con `BUILD SUCCESS` en **1 min**. Surefire registró **169 pruebas aprobadas** en 17 clases, con cero fallos, errores u omisiones. La comparación de nombres de clase y caso confirmó los 157 casos anteriores y 12 nuevos en `AccountApiTests`. Las pruebas se ejecutaron en una copia temporal con PostgreSQL 17 de Testcontainers.

- **RF-11.** `AccountController` reutiliza `PageParameters` junto con `MovementHistoryController`. El filtro por titular se aplica en `AccountRepository` antes de paginar. `AccountService` usa una instantánea de solo lectura con `REPEATABLE_READ`. La respuesta de `AccountPage` contiene solo los cuatro campos del [contrato](07-accounts.md#listado-de-cuentas).
- **H06 resuelto.** Las pruebas de persistencia fuerzan el envío de las cuentas a PostgreSQL y comprueban su existencia. `PostgresAssertions` identifica el SQLSTATE y la restricción o columna concreta cuando está disponible. En el caso del tipo desconocido, PostgreSQL detecta primero la infracción de `ck_movements_transfer_reference`.
- **H06 resuelto en flujos HTTP.** Las aserciones de transferencias comprueban el conjunto completo de participantes, depósitos, reservas y pares de movimientos, incluido el destino de otro titular. Las pruebas de depósitos y retiros verifican el número total de filas. Los datos de los casos que confirman escrituras usan identificadores propios de cada ejecución. El servidor HTTP recibe la cookie anterior después del cierre de sesión y responde 401.

Una verificación complementaria con JUnit Platform ejecutó dos veces las mismas nueve clases en una JVM con reutilización de contextos de Spring. Cada ronda terminó con 108 casos aprobados y cero errores. Después de ambos resúmenes se detuvo el proceso auxiliar, que mantenía abierto el servidor HTTP. El resultado de Maven corresponde a la ejecución independiente de 169 pruebas.

La [guía de integración web](12-web-integration.md) describe el proxy de desarrollo, la sesión, la gestión de CSRF y las claves de idempotencia.

## Verificación de la interfaz web · 26 de diciembre de 2026

La ejecución de `./mvnw verify` registró 169 pruebas aprobadas, sin fallos, errores ni omisiones. En `frontend/` pasaron las ocho pruebas de `npm test` y la compilación de producción. Una copia independiente instalada con `npm ci` generó los mismos archivos de producción.

La prueba de navegador utilizó WebKit 27.2 con Playwright externo al proyecto, Vite por HTTPS y Spring Boot conectado a una instancia independiente de PostgreSQL 17.12. Se verificaron registro, credenciales incorrectas, rotación de sesión, cookies, creación de dos cuentas, copia de UUID, depósitos, retiros, transferencias, comprobantes, paginación, perfil y cierre de sesión. El servidor respondió 401 al consultar la identidad después del cierre.

Después de depositar 100,10 XTS y retirar 0,10 XTS se transfirieron 30,01 XTS. La prueba descartó la primera respuesta 201 y repitió la transferencia por acción explícita con la misma clave. El origen quedó con 69,99 XTS y el destino con 30,01 XTS. También se verificaron el rechazo de una escala excesiva, los fondos insuficientes y la renovación del token después de un 403.

Para verificar el vencimiento por inactividad se usó un plazo de un minuto en una instancia de prueba. A los 90 segundos, la creación de cuenta devolvió 403 y la consulta de identidad devolvió 401. La interfaz volvió al acceso. El recorrido completo se repitió con el plazo habitual de 30 minutos.

Se comprobaron anchos de 320, 390, 768, 1024 y 1440 píxeles en acceso, resumen e historial. Chromium rechazó el certificado local que aceptó WebKit. Quedan pendientes la verificación de confianza en otros navegadores y la comprobación en dispositivos físicos. Los comandos están en la [guía de inicio](../frontend/README.md).

## Validación manual · 26 de diciembre de 2026

El autor comunicó un recorrido manual con **dos usuarios, tres cuentas y seis movimientos confirmados**. Se verificaron el registro, el inicio de sesión y la creación de varias cuentas. Cada usuario vio únicamente sus propias cuentas. Se realizaron depósitos, retiros y transferencias entre cuentas propias y entre distintos titulares. También se comprobó el rechazo por fondos insuficientes y se consultó el historial.

Después de detener y reiniciar los servicios, los datos persistieron. Los saldos finales comunicados fueron **500.000, 250.000 y 100.000 XTS**. Su suma es **850.000 XTS**. Cada transferencia genera dos movimientos, por lo que el recuento de movimientos se distingue del número de instrucciones cursadas.

Este registro recoge la evidencia aportada por el autor. Las capturas de la prueba automatizada corresponden a otra ejecución. El recorrido manual queda fuera del recuento de pruebas automatizadas y de una evaluación independiente de seguridad.

## Evidencia de ejecución anterior a RF-11

La ejecución de `./mvnw clean verify` terminó con `BUILD SUCCESS` en **1 min 30 s**. Surefire registró **157 casos aprobados** en 17 clases, con cero fallos, errores u omisiones. Se conservaron los 130 casos previos y se añadieron 24 de contrato HTTP y 3 de diagnóstico. Los tres errores 500 provocados por las pruebas generaron incidentes identificables. Los avisos de Maven y Byte Buddy se explican en H11 y H12.

Las verificaciones usan Java 25, Maven Wrapper 3.3.4 con Maven 3.10.2, Spring Boot 4.2.0, Jackson 3.1.8 y PostgreSQL 17 de Testcontainers. Se ejecutaron sobre copias del código de trabajo en directorios temporales para preservar la salida local de compilación y aislar el volumen de desarrollo.

Se completaron cinco rondas secuenciales de 15 casos críticos sobre la versión final, con una JVM independiente por intento. Se observaron 75 ejecuciones satisfactorias y un intento adicional fallido durante la inicialización. Los casos repetidos ya forman parte de las 157 pruebas de la suite.

| Ronda | Resultado de Surefire | Duración |
| --- | --- | ---: |
| 1 | 15 aprobados | 45,501 s |
| 2 | 15 aprobados | 35,643 s |
| 3 | 15 aprobados | 23,265 s |
| 4 | 15 aprobados | 26,737 s |
| 5, primer intento | 15 errores de inicialización, 0 fallos de aserción | 36,359 s |
| 5, reintento | 15 aprobados | 21,940 s |

En el primer intento de la quinta ronda Testcontainers perdió la conexión local con Ryuk al iniciar el entorno. El fallo impidió preparar PostgreSQL. Se repitió el mismo selector y la conexión se restableció. La causa de la interrupción local queda sin determinar.

```sh
./mvnw clean verify
```

Para repetir una ronda de concurrencia, reinicio, rollback e idempotencia, ejecutar desde la raíz con Docker disponible.

```sh
./mvnw test '-Dtest=UserApiTests#concurrent*,TransactionApiTests#concurrent*,TransferApiTests#oppositeTransfers*+concurrent*+replays*+scopes*+releases*+distinguishes*,MovementHistoryTests#balanceAndHistory*,TransactionRollbackTests#rollsBackTheEntireTransfer*,TransferRestartTests,HttpWriteContractTests#rejectingAReplay*'
```

La selección cubre registro simultáneo, depósitos y retiros concurrentes, transferencias opuestas, disputa por fondos, clave coincidente o en conflicto, lectura durante una escritura, independencia por usuario, distinción entre claves, recuperación tras falta de fondos o reversión, reintento tras cambio de saldo o reinicio y rechazo de una repetición mal formada.

## Correcciones verificadas

| Hallazgo | Cambio | Evidencia |
| --- | --- | --- |
| H01 · Negociación HTTP | Los cinco POST que devuelven JSON negocian antes de invocar el servicio. Se comprueban calidad, comodines y codificación. El 406 carece de cuerpo | [HttpWriteContractTests](../src/test/java/com/nexuspay/HttpWriteContractTests.java) usa servidor HTTP real, sesiones y CSRF. Compara las cinco tablas y vuelve a enviar una instrucción válida |
| H02 · Propiedades repetidas | Jackson rechaza la segunda aparición de un nombre en un objeto antes de construir la solicitud. Respuesta 400 `INVALID_BODY` | La misma clase cubre registro, cuenta, objetos anidados, importes e identificadores repetidos y reintentos de una transferencia previa |
| H03 · Diagnóstico | El cliente recibe un 500 genérico con identificador de incidencia. El registro incluye la operación, el estado, clases y punto de código disponible | [InternalErrorTests](../src/test/java/com/nexuspay/InternalErrorTests.java) provoca fallos en MVC y autenticación y verifica la exclusión de marcadores. [TransactionRollbackTests](../src/test/java/com/nexuspay/transaction/TransactionRollbackTests.java) cubre el historial |

Las comprobaciones de rechazo comparan identificadores, saldos y versiones de fila de PostgreSQL (`xmin`) antes y después de la petición. La clave de idempotencia se representa mediante el UUID único de transferencia. La prueba usa una base aislada y evita incluir credenciales y hashes en las comparaciones. Las pruebas de éxito verifican saldos, tipos de movimiento y correspondencia entre resultado y clave. Los rechazos de representación previos a la ejecución y la entrega de una respuesta después del commit son garantías distintas. Véase el [contrato HTTP](02-functional-requirements.md#formato-de-las-escrituras).

## Archivos de las correcciones H01 a H03

- El contrato `produces` figura en [UserController](../src/main/java/com/nexuspay/user/controller/UserController.java), [AccountController](../src/main/java/com/nexuspay/account/controller/AccountController.java) y [TransactionController](../src/main/java/com/nexuspay/transaction/controller/TransactionController.java). La selección de JSON para los POST de MVC se centraliza en [JsonResponseConfiguration](../src/main/java/com/nexuspay/common/http/JsonResponseConfiguration.java).
- El lector de Jackson y la salida del filtro de formulario se configuran en [application.properties](../src/main/resources/application.properties). [ApiExceptionHandler](../src/main/java/com/nexuspay/user/controller/ApiExceptionHandler.java) resuelve el 406 y comparte el diagnóstico con [SecurityConfiguration](../src/main/java/com/nexuspay/user/security/SecurityConfiguration.java) a través de [InternalErrorLogger](../src/main/java/com/nexuspay/common/http/InternalErrorLogger.java).
- Las pruebas de regresión se encuentran en [HttpWriteContractTests](../src/test/java/com/nexuspay/HttpWriteContractTests.java) e [InternalErrorTests](../src/test/java/com/nexuspay/InternalErrorTests.java).
- Los contratos y ejemplos se mantienen en [requisitos funcionales](02-functional-requirements.md), [requisitos no funcionales](03-non-functional-requirements.md), [usuarios](06-user-authentication.md), [cuentas](07-accounts.md), [depósitos y retiros](08-deposits-and-withdrawals.md) y [transferencias](09-transfers-and-idempotency.md). Este documento reúne la matriz y el seguimiento de los hallazgos.

## Matriz de los 33 requisitos

**Demostrado** indica que se comprobó el criterio del MVP con código y pruebas. **Parcial** indica una garantía condicionada o con cobertura incompleta. **Pendiente** se reserva para evaluaciones sin evidencia suficiente. El alcance funcional es la API local.

### Requisitos funcionales

| ID | Estado | Criterio y evidencia |
| --- | --- | --- |
| RF-01 | Demostrado | Registro, normalización, unicidad bajo concurrencia y exclusión de credenciales. Rechazo previo al alta por formato o duplicados. `UserApiTests`, `HttpWriteContractTests` |
| RF-02 | Demostrado | Login válido, errores uniformes de credenciales, rotación y acceso a identidad. `UserApiTests`, `NexusPayApplicationTests` |
| RF-03 | Demostrado | 401 sin autenticación cuando se cumple CSRF, 403 por CSRF y 404 equivalente para cuenta ajena o inexistente. `AccountApiTests`, `TransactionApiTests`, `TransferApiTests`, `MovementHistoryTests` |
| RF-04 | Demostrado | Alta de cuentas propias, saldo cero, XTS e historial vacío. Rechazos sin altas. `AccountApiTests`, `MovementHistoryTests`, `HttpWriteContractTests` |
| RF-05 | Demostrado | Solo el titular observa saldos confirmados durante una escritura. `AccountApiTests`, `MovementHistoryTests` |
| RF-06 | Demostrado | Depósito exacto, movimiento único y rechazo por importe, límite, formato y duplicados. `TransactionApiTests`, `HttpWriteContractTests` |
| RF-07 | Demostrado | Retiro total, fondos insuficientes, simultaneidad y ausencia de escrituras tras rechazo. `TransactionApiTests`, `HttpWriteContractTests` |
| RF-08 | Demostrado | Transferencia a cuenta propia o ajena, conservación, par enlazado, validación, 406 y 400 sin efectos. `TransferApiTests`, `HttpWriteContractTests` |
| RF-09 | Demostrado | Reproducción del resultado original, conflictos, simultaneidad y recuperación de una clave tras reinicio. `TransferApiTests`, `TransferRestartTests`, `HttpWriteContractTests` |
| RF-10 | Demostrado | Historial propio, orden por fecha e ID, parámetros, límites y páginas vacías. `MovementHistoryTests` |
| RF-11 | Demostrado | Listado por sesión, exclusión de cuentas ajenas, orden por fecha e ID, página vacía y validación. `AccountApiTests` |

### Requisitos no funcionales

| ID | Estado | Criterio y evidencia |
| --- | --- | --- |
| RNF-01 | Demostrado | Un monolito por funcionalidad con una base, coordinación en servicios y decisiones de representación en la capa HTTP. `AccountService`, `TransactionService`, `JsonResponseConfiguration` |
| RNF-02 | Demostrado | Decimales exactos, 0,10 + 0,20 = 0,30 y rechazo de escala excesiva. `MonetaryRulesTests`, `TransactionApiTests` |
| RNF-03 | Demostrado | Reversión tras enviar escrituras a la base, recuperación de los dos saldos y reutilización de la clave. `TransactionRollbackTests` |
| RNF-04 | Demostrado | Bloqueos en orden ascendente y fondos comprobados bajo bloqueo. Dos retiros de 80 sobre 100 dejan 20. `TransactionApiTests`, `TransferApiTests` |
| RNF-05 | Demostrado | Una reserva por usuario y clave, dos movimientos y resultado original persistente. `TransferApiTests`, `TransferRestartTests` |
| RNF-06 | Parcial | BCrypt, titularidad y exclusión de valores sensibles en los flujos muestreados, incluidos fallos de autenticación. `UserApiTests`, `InternalErrorTests`. Falta cobertura exhaustiva de registros de terceros. La evaluación avanzada de ciberseguridad queda pendiente |
| RNF-07 | Demostrado | Wrapper fijado, V1 a V4 desde cero y reinicio con datos. `NexusPayApplicationTests`, `TransferRestartTests` |
| RNF-08 | Demostrado | JUnit, Mockito, servidor HTTP y PostgreSQL real. H06 resuelto. H05 limita la observación de bloqueos |
| RNF-09 | Demostrado | 400 estructurado, 500 genérico y registro técnico correlacionado con campos controlados. `InternalErrorTests`, `TransactionRollbackTests`. El 406 carece de cuerpo al excluirse JSON |
| RNF-10 | Demostrado | Instantánea de solo lectura y 150 identificadores únicos en páginas de 100 y 50. Las 101 cuentas propias se distribuyen en páginas de 100 y 1. `MovementHistoryTests`, `AccountApiTests` |

### Reglas de negocio

| ID | Estado | Criterio y evidencia |
| --- | --- | --- |
| RN-01 | Demostrado | Unicidad del correo normalizado. `UserServiceTests`, `UserApiTests` |
| RN-02 | Demostrado | Titular único y varias cuentas independientes con saldo inicial cero. `AccountPersistenceTests`, `AccountApiTests` |
| RN-03 | Demostrado | Listado y operaciones reservados al titular y abono permitido a terceros. `AccountApiTests`, `TransactionApiTests`, `TransferApiTests` |
| RN-04 | Demostrado | XTS, escala, positividad, topes independientes y rechazo de importes duplicados. `MonetaryRulesTests`, `TransactionApiTests`, `HttpWriteContractTests` |
| RN-05 | Demostrado | El crédito suma, el débito resta y el saldo disponible limita el débito. `TransactionApiTests` |
| RN-06 | Demostrado | Cuentas distintas, importe común y conservación ante éxito y reversión. `TransferApiTests`, `TransactionRollbackTests` |
| RN-07 | Parcial | La API produce el par correcto y conserva el historial al rechazar. La inmutabilidad y la presencia de ambos movimientos dependen parcialmente de la aplicación. `TransferApiTests`, `TransferPersistenceTests`, H04 |
| RN-08 | Demostrado | Saldo conciliado con abonos y débitos, incluso tras repetir la transferencia. `MovementHistoryTests` |
| RN-09 | Demostrado | Alfabeto, longitud, distinción de mayúsculas y equivalencia de importes válidos. `TransferApiTests` |
| RN-10 | Demostrado | Conflicto por cambio de datos, disponibilidad tras fallo y conservación tras reinicio. `TransferApiTests`, `TransactionRollbackTests`, `TransferRestartTests` |
| RN-11 | Demostrado | Claves diferentes e independencia por usuario. `TransferApiTests` |
| RN-12 | Demostrado | Un único retiro de 80 confirmado frente a dos solicitudes que compiten por 100. `TransactionApiTests` |

**Resultado de la revisión local.** 31 requisitos demostrados y 2 parciales. La evaluación avanzada de ciberseguridad queda pendiente fuera de estos 33 criterios.

## Prioridades restantes para el portafolio

Las prioridades distinguen la publicación del código como ejercicio académico local de un despliegue accesible desde Internet. La segunda modalidad requeriría una revisión específica. La evidencia de H01 a H03 permite presentar los cinco flujos de escritura y el comportamiento ante reintentos en el entorno local.

### H07 · Actualización verificada el 26 de diciembre de 2026

**H07 resuelto.** El [POM](../pom.xml) conserva Spring Boot 4.2.0 y sustituye las propiedades `tomcat.version` y `postgresql.version` del padre. El árbol de Maven y el JAR generado coinciden. Los componentes `tomcat-embed-core`, `tomcat-embed-el` y `tomcat-embed-websocket` usan la misma versión. La comparación con el JAR anterior confirmó que los otros 75 componentes mantuvieron sus versiones.

| Componente | Anterior | Verificado | Compatibilidad y justificación |
| --- | --- | --- | --- |
| pgJDBC | 42.7.14 | 42.7.15 | JDBC 4.2, Java 8 o superior y PostgreSQL 8.4 o superior. Java 25 y PostgreSQL 17 cumplen los mínimos. Incluye correcciones del análisis de SQL, TLS y representación de decimales extremos, entre ellas CVE-2026-134847. Los límites de Nexus Pay reducen la exposición a esos valores. [Descargas](https://jdbc.postgresql.org/download/) · [Notas de la versión](https://jdbc.postgresql.org/changelogs/2026-11-23-42.7.15-release/) |
| Tomcat embebido | 11.0.27 | 11.0.30 | Misma rama 11.0.x, Servlet 6.1 y Java 17 o superior. Incluye correcciones de gestión de recursos y conexiones HTTP/2, como CVE-2026-137918. La configuración local carece de activación explícita de HTTP/2. [Compatibilidad](https://tomcat.apache.org/whichversion.html) · [Avisos de Tomcat 11](https://tomcat.apache.org/security-11.html) |

La revisión incluyó CVE-2026-136767 de Tomcat y CVE-2026-134847 de pgJDBC. Se verificó la disponibilidad de ambos artefactos en Maven Central y se contrastaron los requisitos de ejecución. [Requisitos de Spring Boot](https://docs.spring.io/spring-boot/4.2/system-requirements.html) · [Avisos de Tomcat](https://tomcat.apache.org/security-11.html) · [Notas de pgJDBC](https://jdbc.postgresql.org/changelogs/2026-11-23-42.7.15-release/)

En una copia aislada, `./mvnw clean verify` aprobó 169 pruebas en 17 clases. Se verificaron autenticación, contratos HTTP, precisión, depósitos, retiros, transferencias, concurrencia, rollback, reintentos y persistencia tras reiniciar. `npm ci`, `npm test` y `npm run build` terminaron correctamente, con ocho pruebas web aprobadas.

El nuevo JAR arrancó con Tomcat 11.0.30 y aplicó las cuatro migraciones originales en PostgreSQL 17.12 aislado. WebKit repitió el flujo completo por HTTPS, incluida la pérdida de respuesta de una transferencia y su reintento. Para conservar los servicios locales activos, se usaron puertos alternativos únicamente en la copia de pruebas. Este cierre se limita a las dos actualizaciones de H07.

### Limitaciones documentables en el MVP local

| Hallazgo | Alcance y decisión pendiente |
| --- | --- |
| H04 · Integridad entre tablas | El servicio coordina las escrituras. El esquema por sí solo permite un par incompleto ante escritura directa. Se propone un refuerzo sujeto a aprobación |
| H05 · Esperas y simultaneidad | Las pruebas observan bloqueos y usan límites propios. Falta un presupuesto de espera de la aplicación y una comprobación del bloqueador concreto antes de evaluar mayor concurrencia |
| H08 · Precedencia de CSRF | La sección de [formato de escrituras](02-functional-requirements.md#formato-de-las-escrituras) aclara cómo aplicar RF-03 según el orden de los filtros. Documentación actualizada |
| H09 · Acoplamiento | Los manejadores generales siguen en el módulo de usuario y el repositorio de transferencias conoce DTO del contrato. Valorar su separación cuando se apruebe una refactorización de esos límites |
| H10 · Paginación | El índice cubre el orden solicitado. Desplazamientos grandes y recuentos pueden resultar costosos. La estabilidad entre peticiones depende de un historial estable |
| H11 · Maven | Las consultas de metadatos de dos repositorios transitivos de Flyway devuelven 401. Validar una política de repositorios con caché vacía antes de cambiar el Wrapper o su configuración |
| H12 · Byte Buddy | Mockito adjunta el agente durante las pruebas. Evaluar la carga al inicio de la JVM de Surefire para futuras restricciones del JDK |
| H13 · Demostración | La versión y el estado de `/api/demo/info` son valores ilustrativos. La ruta no sirve como comprobación de salud |

## Propuesta de integridad relacional para H04

**Pendiente de aprobación.** Una futura migración podría reforzar el estado final de las operaciones preservando las cuatro migraciones existentes y la secuencia actual de reserva, bloqueo, débito, crédito y registro.

1. **Comprobar los datos previos.** Conciliar cada saldo con los abonos y débitos. Localizar por transferencia los pares ausentes o incoherentes y las reservas que difieran del resultado. Cualquier discrepancia requiere revisión del responsable antes de migrar.
2. **Exigir el par al confirmar.** Conservar la unicidad de `(transfer_id, type)`. Añadir un disparador de restricción inicialmente diferido, de tipo `AFTER ROW`, sobre transferencias y movimientos. Al cierre de la transacción, cada transferencia debe tener exactamente un `TRANSFER_OUT` en el origen y un `TRANSFER_IN` en el destino, con importe, moneda y fecha coincidentes. Comprobar también el identificador anterior y el nuevo si cambia el vínculo, así como las eliminaciones. Las operaciones corrientes mantienen `transfer_id` nulo. Una validación inmediata de cardinalidad fallaría mientras se inserta el primer movimiento.
3. **Vincular reserva y resultado.** Evaluar una clave única en `transfers` para el conjunto de ID, origen, destino e importe y una FK compuesta diferida desde `idempotency_keys`. La validación final debe comprobar además la existencia de una reserva por transferencia y la titularidad del origen. Mantener la reserva por usuario y clave antes de bloquear las cuentas. Evitar adquirir bloqueos anticipados sobre cuentas desde esa reserva.
4. **Proteger el historial.** Evaluar un rol de ejecución limitado a lectura e inserción para movimientos, transferencias y reservas, con permisos de migración separados. El control del par y la conciliación de saldo cubren invariantes distintas. La conciliación completa quedaría como prueba de integridad para evitar sumar todo el historial en cada operación.
5. **Validar coste y concurrencia.** Probar confirmaciones y reversiones reales con una base V4 con datos, escritura sin par, importe o cuenta incorrectos, reserva divergente, cambio de vínculo y eliminación parcial. Comparar tiempos y bloqueos en operaciones opuestas, reintentos y dos escrituras concurrentes sobre las mismas cuentas. Una infracción debe revertir saldos, movimientos, transferencia y clave juntos.

Las restricciones de fila sirven para validar importes y tipos individuales. PostgreSQL admite diferir la comprobación de restricciones entre filas mediante disparadores de restricción. [Restricciones de PostgreSQL 17](https://www.postgresql.org/docs/17/ddl-constraints.html) · [Disparadores de restricción en PostgreSQL 17](https://www.postgresql.org/docs/17/sql-createtrigger.html)

# 4. Reglas de negocio

## Usuarios y cuentas

| ID | Regla | Criterio de aceptación |
| --- | --- | --- |
| RN-01 | Cada usuario se identifica por un correo único. Para determinar la unicidad se eliminan los espacios exteriores y se convierte el correo a minúsculas. | Registrar `demo@example.test` y después ` Demo@Example.Test ` crea un solo usuario. |
| RN-02 | Cada cuenta pertenece a un único usuario y comienza con saldo cero en la moneda del MVP. Un usuario puede tener varias cuentas. | Dos cuentas del mismo usuario tienen identificadores distintos y saldos independientes. |
| RN-03 | Solo el titular puede ver una cuenta en su listado, consultar su saldo, depositar en ella, retirar de ella o usarla como origen de una transferencia. Una cuenta de otro titular puede recibir una transferencia. | El usuario A puede transferir a la cuenta de B, pero el identificador de destino solo le permite dirigir el abono. Las consultas y los débitos sobre esa cuenta se rechazan. |

## Importes, saldos y movimientos

| ID | Regla | Criterio de aceptación |
| --- | --- | --- |
| RN-04 | Las cuentas y operaciones usan `XTS` como moneda simulada. El saldo se mantiene entre 0,00 y 999999999,99. Cada importe de operación debe ser positivo, alcanzar como máximo 100000000,00 y tener hasta dos decimales. | Se admiten 1, 1,2, 1,20 y 100000000,00. Se rechazan cero, valores negativos, 1,234, 1,230 y 100000000,01. Si un abono excede el saldo máximo, se conserva el saldo anterior y el historial. |
| RN-05 | Un depósito aumenta el saldo. Un retiro o una transferencia de salida lo disminuyen. Todo débito exige que el saldo confirmado disponible sea mayor o igual al importe. | Un débito de 50,00 sobre un saldo de 50,00 se confirma. Un débito de 50,01 sobre ese saldo se rechaza y conserva el historial. |
| RN-06 | Una transferencia mueve el mismo importe entre dos cuentas distintas, con saldo suficiente en el origen. El débito y el crédito se confirman juntos. | Una transferencia de 10,00 reduce el origen en 10,00 y aumenta el destino en 10,00. El total entre ambas cuentas se conserva. Si el importe no puede abonarse dentro del rango admitido, la operación completa se rechaza. |
| RN-07 | Cada depósito o retiro confirmado registra un único movimiento inmutable de tipo `DEPOSIT` o `WITHDRAWAL`. Cada transferencia confirmada registra un `TRANSFER_OUT` en el origen y un `TRANSFER_IN` en el destino, vinculados por el identificador de transferencia. | Los movimientos muestran un importe positivo y un tipo que indica su sentido. Una operación rechazada o revertida antes de la confirmación deja el historial intacto. |
| RN-08 | El saldo debe coincidir con el saldo inicial más la suma de los abonos menos la suma de los débitos confirmados. El titular consulta el historial en modo de solo lectura. Tanto `DEPOSIT` como `TRANSFER_IN` indican `CREDIT`. Los tipos `WITHDRAWAL` y `TRANSFER_OUT` indican `DEBIT`. | Tras depositar 100,00, retirar 15,00 y transferir 30,00 desde la cuenta, el saldo es 55,00 y concuerda con los tres movimientos registrados. Una repetición idempotente conserva el historial de ambas cuentas. |

## Transferencias duplicadas y concurrencia

| ID | Regla | Criterio de aceptación |
| --- | --- | --- |
| RN-09 | La clave `Idempotency-Key` identifica una única transferencia confirmada por usuario. Distingue mayúsculas y minúsculas y admite de 1 a 128 caracteres ASCII de la clase `[A-Za-z0-9._:-]`. Si se reenvía la misma clave con las mismas cuentas y el mismo importe normalizado, se devuelve el resultado original con HTTP 201. | Tras confirmar una transferencia de 10,00, reenviarla con los mismos datos y un importe de 10,0 devuelve el mismo identificador sin generar movimientos. |
| RN-10 | Reutilizar una clave confirmada con otro origen, destino o importe genera un conflicto. Si no hubo confirmación, la clave sigue disponible para reintentar. Las claves confirmadas se conservan durante la vida de los datos del MVP. | Una solicitud fallida por falta de fondos puede confirmarse con la misma clave después de recibir un depósito. A partir de entonces, reutilizarla para un importe distinto devuelve 409. |
| RN-11 | Dos transferencias idénticas con claves diferentes representan dos instrucciones distintas. La deduplicación compara solicitudes dentro de la misma clave y el mismo usuario. | Con fondos para ambas, se confirman dos transferencias de 10,00 entre las mismas cuentas con claves distintas. Dos usuarios pueden utilizar el mismo valor de clave de forma independiente. |
| RN-12 | Los fondos se vuelven a comprobar dentro de la operación transaccional que efectúa el débito, después de adquirir el bloqueo de la cuenta. | Dos retiros concurrentes de 80,00 sobre un saldo de 100,00 producen un solo retiro confirmado, un movimiento de retiro y un saldo final de 20,00. |

La validación de la escala se realiza sobre el importe recibido antes de cualquier conversión a `NUMERIC(11,2)`. El sistema rechaza más de dos decimales sin redondear, incluso si el tercer decimal es cero. El límite de la operación y el límite del saldo resultante se comprueban por separado.

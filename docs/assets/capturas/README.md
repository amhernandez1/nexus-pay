# Capturas de Nexus Pay

Las imágenes disponibles proceden de la ejecución de WebKit del 26 de diciembre de 2026 con PostgreSQL aislado. El recorrido utilizó identidades ficticias y cuentas de prueba. Los UUID visibles en el historial y el comprobante corresponden a cuentas y operaciones de esa ejecución. Las imágenes ilustran la interfaz y pertenecen a un escenario distinto del [registro manual de tres cuentas](../../11-mvp-verification.md).

| Vista | Archivo previsto | Estado |
| --- | --- | --- |
| Inicio de sesión | [inicio-sesion.png](inicio-sesion.png) | Disponible |
| Registro | `registro.png` | Pendiente |
| Resumen principal | [resumen.png](resumen.png) | Disponible |
| Administración de cuentas | `mis-cuentas.png` | Pendiente |
| Confirmación de operaciones | `confirmacion-operacion.png` | Pendiente |
| Comprobante | [comprobante-transferencia.png](comprobante-transferencia.png) | Disponible |
| Historial de movimientos | [historial-movil.png](historial-movil.png) | Disponible |
| Perfil | `perfil.png` | Pendiente |

## Incorporación de nuevas imágenes

1. Ejecutar el [recorrido local](../../../frontend/README.md) con una identidad ficticia y una base de pruebas. Para el perfil, usar un correo del dominio reservado `example.test`.
2. Capturar la vista real con los campos de contraseña vacíos. Revisar la imagen completa, los datos visibles y los metadatos. Excluir datos personales, credenciales, cookies, tokens e identificadores de usuarios reales.
3. Guardar la imagen en PNG con el nombre previsto. Registrar su fecha, entorno y procedencia. Incorporar la referencia relativa y el texto alternativo al [README principal](../../../README.md) después de verificar el archivo.

La [identidad visual](../identidad/) reúne la cabecera y las insignias tecnológicas. La cabecera usa la marca y la onda de la interfaz. Las insignias son recursos locales y deben revisarse si cambian las versiones.

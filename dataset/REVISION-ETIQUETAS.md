# Revisión de etiquetas (borrador del 29/11/2026)

## 0. Decisiones del 30/11 (aplicadas)

- NIF extranjeros: se admiten como NIF-IVA intracomunitario, tal cual impresos (07, 28, 32–35).
- Google Pay → `OTHER` (25, 26, 35), sin cambios.
- ticket-29 (Epic, total 0 €) fuera del dataset: movido a `dataset/excluded/` (ignorado por git). Queda el hueco en el 29.
- ticket-03 Popeyes: base calculada (total − IVA), se queda así.
- ticket-25/26 Glovo: `vatLines: []`. No se puede calcular mejor: no se imprime el tipo de la comida y la propina (1,57 €) no lleva IVA.
- Fotos `ticket0N-*.jpg` renombradas a `ticket-0N-*.jpg`. Todas siguen el patrón `ticket-NN-PP.jpg`.

Ahora: **36 tickets etiquetados, 55 fotos.**

Etiquetas generadas así: borrador con el modelo local (`send_receipt.py` con todas las partes de cada ticket) y después cada campo revisado contra la foto. Todo lo que el modelo tenía mal está corregido. Abajo están las decisiones que debes confirmar tú.

## 1. Cambios hechos el 29/11 (resueltos)

- **ticket-09**: borrada la foto `09-00`, que era el recibo de Anthropic Ireland de 6,05 USD, la misma operación que `ticket-07`. La antigua `09-01` (Anthropic PBC, 21,78 €, 01/06/2026) se ha renombrado a `ticket-09-00.jpg`. `ticket-09.json` ya la describe.
- **ticket-10 / ticket-11**: eran dos entradas de cine distintas de la misma compra. La antigua `ticket-10-01.jpg` es ahora `ticket-11-00.jpg` (el número 11 estaba libre). `ticket-11.json` tiene los mismos valores que el 10, porque las dos entradas son idénticas salvo la butaca: CINESA, A08109506, 13/07/2026, 14,90 €, 10 %: 13,55 + 1,35.

Ahora hay **37 tickets (00–36), uno por número, y 57 fotos.**

## 1b. Pendiente para el día 2, tarea 3

- **Nombres de fichero**: `ticket00-00.jpg` … `ticket06-00.jpg` no llevan guion, a diferencia de `ticket-07-00.jpg` en adelante. Las etiquetas se llaman `ticket-NN.json`, así que `find_image` de `validate_labels.py` tiene que buscar `ticket-NN-*.jpg` (aceptando también la variante sin guion) o hay que renombrar esas 7 fotos. Esto **no lo he tocado**.

## 2. Fallarán en `validate_labels.py`

Comprobación rápida con las reglas del día 2:

| Ticket | Problema | Qué he hecho |
| --- | --- | --- |
| 02 Costco | IVA 10 %: 188,63 × 10 % = 18,86, pero imprime 18,82 (0,04 de diferencia). Las sumas totales sí cuadran. | Etiquetado tal cual. **Mal impreso**: el IVA se calcula por línea. |
| 03 Popeyes | Solo imprime "10 % IVA 4,57" y el total 49,89; **no imprime la base**. 45,32 × 10 % = 4,53. | Base = total − IVA = 45,32 (calculada, no impresa). Alternativa: `vatLines: []`. |
| 07, 28, 29, 32–35 | NIF extranjero (IE…, NL…, EU…), que no son 9 caracteres. | Lo dejo como impreso. Hay que decidir si el esquema admite IVA intracomunitario o si se pone `null`. |
| 23 Booking (Bélgica) | IVA belga del 12 %, que no es 0/4/10/21. Sin fecha de emisión. | Etiquetado tal cual, `issueDate: null`. |
| 25, 26 Glovo | El único desglose impreso es el de la tarifa de servicio (0,25 + 0,05); la comida no lleva desglose. | `vatLines` con esa línea, por eso no cuadra con el total. Alternativa: `[]`. |
| 29 Epic Games | Total 0,00 € (juego gratis con descuento del 100 %). | Falla `total > 0`. Propuesta: sacarlo del dataset. |
| 36 Booking (Francia) | Base + IVA = 70,56; el precio final de 75,46 incluye 4,90 € de tasa turística. Sin fecha de emisión. | `total` = 75,46 (lo que se paga), `issueDate: null`. |

## 3. Decisiones de criterio (revisa que te parezcan bien)

- **merchant.name**: he usado la marca, no la razón social: `IKEA` (también en 04, aunque arriba pone "IKEA LEGANÉS"), `Movistar` (la cabecera dice "Fusión", que es el nombre de la tarifa), `CINESA`, `Glovo` (el NIF B67282871 es de Glovo, no de McDonald's), `Steam`, `Remitly`, `Airbnb`, `Booking.com` (en 23 y 36 el vendedor real es el hotel).
- **Movistar (13–17)**: CIF **A82018474** (impreso en vertical en el margen; el modelo leyó A28018474). Pago `OTHER` (domiciliación en CaixaBank). En 16 y 17 la base e IVA van con 4 decimales tal como están impresos.
- **Google Pay → `OTHER`** (25, 26, 35). Si prefieres `CARD`, cámbialo en las tres.
- **ticket-01 Hiper Usera**: el modelo puso `CASH` por el logo "CASH"; el ticket no dice forma de pago, así que va `null`.
- **ticket-10 Cinesa**: `issueDate` = 13/07/2026 (fecha de compra), no 24/07 (fecha de la sesión).
- **ticket-30 Google Play**: solo "Includes VAT of 0,52 €", sin tipo ni base, así que `vatLines: []`.
- **ticket-08 Epic**: solo está la página 1 de 3; el total de 13,49 € sale del precio del artículo (no se ve la página del total).
- **Moneda**: 07 en USD (6,05 $), 31 en USD (25,00 $); el resto en EUR.

## 4. No son tickets de compra españoles

12 (transferencia CaixaBank), 18 (envío de dinero con Remitly), 23 y 36 (reservas de hotel en el extranjero), 24 (reserva de parking), 32–35 (Airbnb). Valen como casos difíciles, pero no se parecen al reparto de la tabla del día 2 (supermercado, restaurante, gasolinera, farmacia…). Faltan gasolineras y farmacias.

# Análisis de errores (día 6)

**Ejecución analizada:** `evals/results/2026-11-30T21-31-08.jsonl` · qwen3.6-35b (local) · 36 tickets · temperatura 0.2.
El prompt de esa ejecución salió etiquetado como `v3`, pero su texto es exactamente el `v2` actual: el "v3" de entonces solo añadía el mensaje para tickets de varias fotos y se ha vuelto a llamar `v2`.

**Pendiente:** las ejecuciones a temperatura 0 (local ×2, Haiku y Sonnet). Cuando estén, añade sus fallos con
`uv run failures.py results/<run>.jsonl`.

## Los 10 primeros fallos

| Ticket | Campo | Esperado | Obtenido | Modelo | Causa |
| --- | --- | --- | --- | --- | --- |
| ticket-01 | paymentMethod | null | CASH | qwen local | Campo equivocado: "CASH" es parte del nombre de la tienda (HIPER USERA CASH IFA), no el método de pago |
| ticket-02 | merchant.name | COSTCO WHOLESALE | COSTCO WHOLESALE SPAIN, S.L.U. | qwen local | Campo equivocado: razón social en vez de marca (la normalización quita "slu", pero no "spain") |
| ticket-03 | vatLines | 10%: 45.32 + 4.57 | 10%: 45.35 + 4.54 | qwen local | Inventado: el ticket imprime IVA 4,57 y total 49,89, pero no la base; el modelo recalculó base y cuota en vez de copiar la cuota |
| ticket-04 | merchant.name | IKEA | IKEA LEGANÉS | qwen local | Campo equivocado: nombre de la tienda concreta en vez de la marca |
| ticket-10 | merchant.name | CINESA | Parquesur | qwen local | Campo equivocado: nombre del cine (centro comercial) en vez de la marca |
| ticket-10 | issueDate | 2026-07-13 | 2026-07-24 | qwen local | Campo equivocado: fecha de la sesión ("Fecha: 24/07") en vez de la de compra (13/07, junto al nº de transacción) |
| ticket-11 | merchant.name | CINESA | Parquesur | qwen local | Campo equivocado: igual que ticket-10 (misma plantilla) |
| ticket-11 | issueDate | 2026-07-13 | 2026-07-24 | qwen local | Campo equivocado: igual que ticket-10 |
| ticket-13 | merchant.name | Movistar | Fusión | qwen local | Campo equivocado: "Fusión" es el producto de la cabecera; la marca solo aparece como logo y en el pie |
| ticket-13 | merchant.taxId | A82018474 | A28018474 | qwen local | Legibilidad: el CIF va en vertical y en letra muy pequeña en el margen; dígitos transpuestos |

## Todos los fallos de la ejecución (36)

| Causa | Fallos | Detalle |
| --- | --- | --- |
| Campo equivocado | 27 | **16 de `merchant.name`** (razón social, tienda concreta, producto o comercio en vez de la plataforma), 3 de `issueDate` (sesión de cine ×2, check-in de hotel), 8 de `paymentMethod` (CASH del nombre de la tienda, domiciliación ×5 no contemplada en el prompt, Google Pay ×2) |
| Legibilidad | 5 | CIF vertical de Movistar (ticket-13 a 17) |
| Inventado | 2 | ticket-03 (cuota recalculada), ticket-30 (tipo 21 % deducido: Google Play solo imprime "Includes VAT of 0,52 €") |
| Error de etiqueta (posible) | 2 | ticket-25 y 26 (Glovo): sí imprime "Taxable amount 0.25 € plus VAT (21%) 0.05 €" para el servicio. Revisar si la etiqueta `vatLines: []` es la que quieres |
| Formato | 0 | |

**Cuidado al leer los números:** ticket-13 a 17 son cinco facturas de Movistar con la misma plantilla, y ticket-10/11 son dos entradas de Cinesa. Un solo problema cuenta varias veces: hay unas 14 causas distintas, no 36.

### Criterios de etiqueta que conviene confirmar

No he tocado ninguna etiqueta. Estas cuatro dependen de un criterio tuyo, y el prompt debería decir lo mismo que la etiqueta:

- **Plataforma o comercio:** Booking.com o el hotel (ticket-23, 36), Glovo o McDonald's (ticket-25, 26). En Booking, el texto dice que el hotel "handles all payments", así que el vendedor real es el hotel.
- **Google Pay (ticket-25, 26):** la etiqueta dice `OTHER` y el modelo `CARD`. El prompt v2 no lo resuelve: Google Pay es una cartera que cobra en una tarjeta.

## Qué atacar en el v3

1. **`merchant.name`: 16 de 36 fallos, y falla en el 44 % de los tickets.** Todos los casos son "campo equivocado", no "legibilidad", así que el prompt puede arreglarlos: pedir la marca comercial y no la razón social, la tienda concreta ni el nombre del producto. Es el cambio del `v3`.
2. **`paymentMethod` con domiciliación (5 fallos, una sola causa):** añadir "domiciliación / recibo a tu cuenta → OTHER". Lo dejo para un `v4`, porque el día 7 pide un cambio por versión.
3. **Fecha de compra frente a fecha del servicio (3 fallos):** lo mismo, para un `v5`.

El CIF vertical (legibilidad) no se arregla con el prompt: lo caza el validador (los 5 tickets tienen `issueCount = 1`) y es el argumento para el reintento del día 8.

## ¿Qué habría cazado el validador del día 3?

De los 4 fallos de `vatLines`, solo ticket-25 y 26 tienen avisos (`issueCount = 1`), y no sé si esos avisos son del IVA. ticket-03 cuadra aritméticamente (45,35 + 4,54 = 49,89) y ticket-30 también: un validador aritmético no puede cazar un IVA inventado que cuadra. En cambio, sí caza los 5 CIF mal leídos (dígito de control).

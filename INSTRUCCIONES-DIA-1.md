# Día 1 · Arranque y primera extracción

Objetivo: que una foto real de un ticket devuelva JSON con comercio, total e IVA. Tiempo: unas 3 h.

Borra este fichero cuando acabes; el README del repo está en inglés para el portfolio.

## 1. Instala lo necesario

- JDK 21 (por ejemplo Temurin) e IntelliJ IDEA, que ya trae Kotlin.
- Docker. Hoy no lo usas, pero lo necesitas el día 4.
- uv para Python: `curl -LsSf https://astral.sh/uv/install.sh | sh`

## 2. Crea la API key

1. Entra en la consola de desarrolladores de Claude (https://platform.claude.com). Se paga aparte de tu suscripción de Claude.ai.
2. Carga un crédito pequeño y pon un límite de gasto mensual.
3. Crea una API key y expórtala en tu shell (o en `~/.bashrc`):

```bash
export ANTHROPIC_API_KEY=sk-ant-...
```

## 3. Genera el proyecto y copia el esqueleto encima

```bash
curl https://start.spring.io/starter.zip \
  -d type=gradle-project-kotlin \
  -d language=kotlin \
  -d javaVersion=21 \
  -d groupId=dev.robert \
  -d artifactId=receipt-extractor \
  -d name=receipt-extractor \
  -d packageName=dev.robert.receipts \
  -d dependencies=web,actuator,spring-ai-anthropic \
  -d baseDir=receipt-extractor \
  -o receipt-extractor.zip

unzip receipt-extractor.zip
cp -r receipt-extractor-dia1/. receipt-extractor/
rm receipt-extractor/src/main/resources/application.properties
```

Sin `bootVersion`, Initializr usa su versión por defecto (Spring Boot 4.2.0 hoy) y elige la versión de Spring AI compatible. Si prefieres la web: https://start.spring.io con Gradle - Kotlin, Kotlin, Java 21 y las dependencias Spring Web, Spring Boot Actuator y Anthropic Claude.

El esqueleto no trae `ReceiptExtractorApplication.kt` ni `build.gradle.kts`: usas los que genera Initializr.

## 4. Arranca el servicio

```bash
cd receipt-extractor
./gradlew bootRun
```

En IntelliJ: abre la carpeta, deja que importe Gradle y añade `ANTHROPIC_API_KEY` en las variables de entorno de la configuración de ejecución.

`./gradlew build` también necesita la variable: el test `contextLoads` que genera Initializr arranca el contexto completo.

## 5. Manda tu primer ticket

Haz una foto a un ticket, guárdala como `dataset/images/ticket-001.jpg` (JPEG, no HEIC) y:

```bash
cd evals
uv sync
uv run send_receipt.py ../dataset/images/ticket-001.jpg
```

Compara el JSON con el ticket. Fíjate en `latencyMs` y en los tokens: son los números que mediremos en los evals.

## 6. Súbelo a GitHub

```bash
git init
git add .
git commit -m "Day 1: first receipt extraction"
gh repo create receipt-extractor --public --source=. --push
```

Comprueba que `dataset/images/` no se ha subido (está en `.gitignore`).

## 7. Lee el código: Kotlin en 15 minutos

| Fichero | Qué fijarte | Equivalente en Java |
| --- | --- | --- |
| `domain/Receipt.kt` | `data class`, `val`, `String?` | record con campos `final`; `?` = puede ser null y el compilador te obliga a tratarlo |
| `api/ReceiptController.kt` | `image.isEmpty`, `?.let { }`, `?:` con `throw`, `when` como expresión, `companion object`, `mapOf(a to b)`, `"${...}"` | getters como propiedades, `Optional.map`, `orElseThrow`, `switch` con retorno, `static`, `Map.of`, `String.format` |
| `extraction/ReceiptExtractor.kt` | inyección en el constructor primario, lambda `{ spec -> ... }`, `Receipt::class.java` | constructor con `@Autowired` implícito, `Consumer<T>`, `Receipt.class` |
| `extraction/Prompts.kt` | `object`, `const val`, `"""..."""` + `trimIndent()` | singleton, `static final`, text block |

## 8. Ejercicios (20 minutos)

1. **Kotlin:** añade `paymentMethod: PaymentMethod?` a `Receipt`, con `enum class PaymentMethod { CARD, CASH, OTHER }`. Añade la regla al prompt, sube `Prompts.VERSION` a `v2` y comprueba que aparece en la respuesta.
2. **Python:** añade a `send_receipt.py` una opción `--summary` que imprima una sola línea: `Supermercado Ejemplo | 23.45 EUR | 2140 ms | 1650+210 tokens`.

## Hecho cuando

Un ticket real devuelve JSON con comercio, total e IVA y el repo está en GitHub. Pásame ese JSON y el diff de los dos ejercicios.

## Si algo falla

| Síntoma | Causa probable |
| --- | --- |
| Error de compilación en Kotlin | Pégamelo. El esqueleto no está compilado: en mi entorno no pude descargar las dependencias de Spring |
| `Could not resolve placeholder 'ANTHROPIC_API_KEY'` | Falta la variable de entorno en esa terminal o en IntelliJ |
| Error 401 de Anthropic | API key mal copiada |
| Error de crédito o 429 | Sin saldo en la consola, o demasiadas peticiones seguidas |
| HTTP 415 | Formato de imagen no soportado (HEIC): exporta a JPEG |
| HTTP 502 o error al convertir el JSON | El modelo devolvió algo que no encaja con `Receipt`: pégame el log |

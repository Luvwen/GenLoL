# Categoría de un campeón por posición

`GET /campeones/{id}/estadisticas` dice cuánto se juega un campeón y cuánto gana, pero no si eso es mucho o poco. La categoría (S, A, B, C o D) lo compara con los demás de su Rol (KAN-115). Se llama Categoría y no "tier" porque Tier ya es el escalón de ranked.

## Fórmula

**Comparables**: los campeones con 20 Partidas o más en el Rol, con los mismos filtros de tier y región, sobre las Partidas del [ADR 0008](0008-muestra-apex.md).

1. Winrate ajustado = (victorias + 10) / (partidas + 20). Acerca al 50 % las muestras chicas: 14 victorias en 20 Partidas (70 %) valen 60 %.
2. Cada métrica pasa a percentil entre los comparables: 100 × (cantidad por debajo + 0,5 × empatados, sin contarse) / (N − 1).
3. Puntaje = 0,50 × winrate + 0,30 × pick rate + 0,20 × ban rate, redondeado a un decimal.
4. Letra, según ese puntaje redondeado (el que se muestra): **S** desde 80, **A** desde 65, **B** desde 45, **C** desde 30 y **D** por debajo.

Ejemplo: percentiles 90, 70 y 60 dan 45 + 21 + 12 = 78, una A.

## Por qué así

- El winrate es la medida más directa de la fuerza: la mitad del puntaje. El pick rate refleja preferencia y se apoya en más Partidas. El ban rate pesa menos porque no distingue el Rol.
- Los percentiles ponen las tres métricas en la misma escala y un valor extremo no las distorsiona.
- Los cortes son fijos: no obligan a que haya una S cuando nadie destaca.
- Pesos, cortes y mínimos son constantes del código, no parámetros del pedido ni configuración: cambiarlos cambia el significado de la letra y se decide acá.

## Cuándo no hay categoría

- `MUESTRA_INSUFICIENTE`: el campeón tiene menos de 20 Partidas en el Rol. Va primero.
- `POCOS_COMPARABLES`: hay menos de 10 comparables, contándolo.
- `NO_DISPONIBLE`: falló el agregado o alguna de sus consultas superó los 2 segundos. El resto de la respuesta sale igual.

**Sin ban rate**: con filtro de tier, o con menos de 100 Partidas con dato de baneos, los pesos son 0,625 y 0,375 (la misma proporción de 50 a 30).

## Cálculo

Sale del agregado por (tier, región) del pick rate y el ban rate, que ya cuenta Partidas y victorias de cada campeón en cada Rol. No suma consultas y la cantidad no depende de cuántos campeones haya. El puntaje se calcula en memoria al responder, con enteros y una sola división, así que los empates son exactos. El [ADR 0007](0007-estadisticas-de-campeones.md) dice cuándo pasar a tablas acumuladas.

## Límites

- Con la muestra actual, casi todos los campeones pueden salir sin categoría.
- Hereda el sesgo de la muestra: compara dentro de nuestras Partidas, no de todo el juego.
- Un campeón muy baneado por su Rol principal suma también en uno secundario.

## Alternativas descartadas

- **Solo winrate**: con muestras chicas premia a los poco jugados.
- **Repartir las letras por cupos** (el 10 % mejor es S): siempre habría una S.
- **Normalizar con la media y el desvío**: un valor extremo mueve a todos.

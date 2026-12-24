# beeswax

A spans-first [Cooklang](https://cooklang.org) parser in pure Kotlin
(Kotlin Multiplatform `commonMain`, zero dependencies).

The honeyguide bird famously eats beeswax; this library digests `.cook`
files for the Honeyguide recipe app — and for anyone else who needs one.

Every parsed token — ingredient, cookware, timer, section, note, metadata —
carries exact offsets into the source text. The parser never re-serializes a
document; the only mutation offered is a surgical span replacement, so
byte-exact file fidelity is guaranteed by construction.

## Usage

```kotlin
import house.rookery.beeswax.CooklangParser
import house.rookery.beeswax.QuantityRewrite

val source = file.readBytes().decodeToString()
val recipe = CooklangParser.parse(source)

recipe.metadataMap()["servings"]            // "8"
recipe.sections.map { it.name }             // [null, "Yukone", "Dough", …]
recipe.ingredients.map { it.name }          // occurrence-ordered, spans included

// Surgical edit: replace ONE occurrence's quantity, touch nothing else.
val milk = recipe.ingredients.first { it.name == "milk" }
val newSource = QuantityRewrite.rewriteQuantity(source, milk, "350", "ml")
file.writeBytes(newSource.encodeToByteArray())
```

The parser is total: it never throws on any input — malformed tokens are
preserved as plain text, matching the canonical Cooklang test suite.

## Extensions

One extension beyond the core spec is understood: **intermediate preparations**, as in
[cooklang-rs](https://docs.rs/cooklang/latest/_extensions). A step can refer to what an
earlier step or section made, and the reference reads like an ingredient without being one:

```cooklang
== Prep ==

Whisk @broth{1/3%cup} and @soy sauce{2%tsp}.

== Cook ==

Fry the @onion{1}. Stir the @&(=~1)sauce mixture{} and pour it over the @&(~1)onion{}.
```

| Form | Refers to |
|---|---|
| `@&(~1)name{}` | the step 1 back in this section (notes are not counted) |
| `@&(2)name{}` | step 2 of this section |
| `@&(=2)name{}` | section 2 |
| `@&(=~1)name{}` | the section 1 back |

These come out as `IntermediateToken`, never as `IngredientToken`, so they are not in
`recipe.ingredients`; `recipe.intermediates` lists them and `recipe.resolve(token)` returns the
step or section referred to (null unless it is an earlier one). A target that is not one of
the four forms leaves the text as plain text. The plain reference modifier without a target
(`@&flour{300%g}`) and the other cooklang-rs modifiers are not supported.

## Testing

- Unit tests per grammar production (`src/commonTest`)
- The canonical [cooklang/spec](https://github.com/cooklang/spec) test suite, vendored,
  run on every target
- A curated 14-recipe real-world fixture set (multi-occurrence ingredients,
  unicode, ranges, text quantities, sections, notes)
  (the fixtures are the maintainer's own recipes, shared freely — see LICENSE)
- An oracle run cross-checking every fixture against the `cook` CLI
  (skipped automatically when `cook` is not installed)
- A local-only full-collection sweep for the maintainer:
  `./gradlew jvmTest --rerun --tests "house.rookery.beeswax.FullCorpusSweepTest" "-Pbeeswax.corpusDir=/path/to/recipes"`
  — skips cleanly when the property is unset, so CI needs no private recipes

Run everything: `./gradlew build` (the Wasm browser tests need a Chrome or
Chromium; point `CHROME_BIN` at it if Gradle cannot find one)

## Status

Pre-release. JVM and Wasm (`wasmJs`) targets, from the same pure `commonMain`
code. Consume via Gradle composite build
(`includeBuild`); Maven publishing comes later.

License: Apache-2.0.

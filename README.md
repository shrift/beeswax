# beeswax

A spans-first [Cooklang](https://cooklang.org) parser in pure Kotlin
(Kotlin Multiplatform `commonMain`, zero dependencies).

The honeyguide bird famously eats beeswax; this library digests `.cook`
files for the Honeyguide recipe app — and for anyone else who needs one.

Every parsed token — ingredient, cookware, timer, section, note, metadata —
carries exact offsets into the source text. The parser never re-serializes a
document; edits are surgical span replacements, so file fidelity is guaranteed
by construction.

Status: pre-release. JVM target only for now. Consume via Gradle composite
build (`includeBuild`); Maven publishing comes later.

License: Apache-2.0.

# Folio engineering contract

## Module boundaries

- `:app` is the application composition root. It wires modules and owns the manifest and launcher activity; feature UI never reads the database directly.
- `:core:common` holds shared primitives with no feature ownership.
- `:core:designsystem` owns shared Compose components, themes, and design tokens.
- `:core:hardware` owns Android hardware and platform integrations.
- `:core:database` owns Room entities, DAOs, and database implementations.
- `:core:network` owns shared HTTP and network transport.
- `:core:storage` owns file and preference access.
- `:core:backup` owns backup and restore orchestration.
- `:core:domain` owns business models, use cases, and contracts such as `UnifiedMangaSource` and `UnifiedAnimeSource`; it does not depend on features or source adapters.
- `:source-bridge` adapts external source libraries to domain contracts. Injekt and RxJava are quarantined here and must not be used by any other module.
- `:source-parsers` hosts built-in Kotatsu/Kototoro parsers and the dynamic `.jar` parser plugin loader. It implements `UnifiedMangaSource` and `UnifiedAnimeSource` from `:core:domain`, like `:source-bridge`.
- `:source-bridge` is the only module allowed to host Mihon/Aniyomi extension API compatibility types and to use Injekt or RxJava. APK and DEX extensions are private runtime code and must be verified and made read-only before loading.
- `:source-parsers` keeps Kotatsu parser dependencies private to that module; parser and APK extensions expose only `:core:domain` source contracts to features.
- `:feature:library`, `:feature:browse`, `:feature:reader`, `:feature:player`, and `:feature:settings` own their user-facing flows and view models. They use domain contracts and the design system; they never access Room or database implementations directly.
- `:macrobenchmark` contains performance instrumentation and benchmark code only.

Dependencies point inward to shared core and domain contracts. Platform persistence stays behind domain-facing APIs. Do not move Injekt or RxJava out of `:source-bridge`.

## Runtime and security rules

- `GlobalScope` and `runBlocking` are forbidden in production code.
- Every AGSL shader must be gated on `Build.VERSION.SDK_INT >= 33` and use a single rendering pass.
- Mark every dynamically loaded DEX/APK file and every unpacked `.so` file read-only with `setReadOnly()` before loading it.
- Every shipped native library must have 16 KB ELF alignment.
- Do not commit local SDK paths, signing keys, APKs, AABs, or scratch screenshots.
- Use Conventional Commits for every commit.

## Build and test commands

Run these from the repository root:

```sh
./gradlew :app:compileDebugKotlin
./gradlew testDebugUnitTest
./gradlew spotlessCheck
./gradlew lintDebug
```

## Change discipline

Keep dependencies within the module boundaries above. Add tests for non-trivial behavior and keep generated or local machine files out of version control.

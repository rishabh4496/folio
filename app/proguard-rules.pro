# Room resolves this generated class from FolioDatabase's name at runtime.
-keepnames class com.folio.core.database.FolioDatabase
-keep class com.folio.core.database.FolioDatabase_Impl { *; }

# Keep JNI method/class names so the native symbols in libfolio_super_res.so remain resolvable.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Mihon and Aniyomi extension bytecode is loaded with DexClassLoader and links against these API names.
-keep class eu.kanade.tachiyomi.** { *; }

# Dynamic Kotatsu parser bundles link against these stable parser API types and class names.
-keep interface org.koitharu.kotatsu.parsers.ParsersBundle { *; }
-keep interface org.koitharu.kotatsu.parsers.MangaParser { *; }
-keep class org.koitharu.kotatsu.parsers.MangaLoaderContext { *; }
-keep class org.koitharu.kotatsu.parsers.core.ParsersBundleImpl { *; }
-keep class org.koitharu.kotatsu.parsers.model.** { public protected *; }
-keep interface org.koitharu.kotatsu.parsers.model.** { *; }
-keep class org.koitharu.kotatsu.parsers.config.** { public protected *; }
-keep interface org.koitharu.kotatsu.parsers.config.** { *; }

# Dynamic Folio video parser plugins implement this API across a class-loader boundary.
-keep interface com.folio.source.parsers.FolioVideoParserPlugin { *; }
-keep interface com.folio.source.parsers.BuiltInVideoParser { *; }
-keep interface com.folio.core.domain.model.UnifiedMangaSource { *; }
-keep interface com.folio.core.domain.model.UnifiedAnimeSource { *; }
-keep interface com.folio.core.domain.model.MediaItem { *; }
-keep interface com.folio.core.domain.model.ReadingUnit { *; }
-keep class com.folio.core.domain.model.MediaType { *; }
-keep class com.folio.core.domain.model.SourceKind { *; }
-keep class com.folio.core.domain.model.SourceContentRating { *; }
-keep class com.folio.core.domain.model.UnifiedSourceDescriptor { *; }
-keep class com.folio.core.domain.model.SourceSearchRequest { *; }
-keep class com.folio.core.domain.model.SourcePage { *; }
-keep class com.folio.core.domain.model.EpisodeStream { *; }
-keep class com.folio.core.domain.model.MangaItem { *; }
-keep class com.folio.core.domain.model.ChapterItem { *; }
-keep class com.folio.core.domain.model.AnimeItem { *; }
-keep class com.folio.core.domain.model.EpisodeItem { *; }

# The benchmark-only provider is referenced by a variant manifest and must survive R8 there.
-keep class com.folio.app.benchmark.BenchmarkFixtureProvider { *; }

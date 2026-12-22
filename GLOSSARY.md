# Folio

Folio stores manga and anime in one library while keeping each format's reading or playback progress distinct.

## Library

**Media item**:
A saved manga or anime title, identified by a Folio ID and its source ID and URL.

**Chapter**:
A manga reading unit belonging to a **Media item**, with page progress and bookmark state.

**Episode**:
A video playback unit belonging to a **Media item**, with playback time, seen state, and optional filler metadata.

**Source ID**:
A 64-bit identifier assigned by a manga or anime source; it is meaningful together with that source's URL.

**Unified source**:
A manga or anime provider that presents search results, details, reading units, and media links through Folio's domain contracts.

**Extension store**:
A repository that publishes installable manga or anime source extensions and identifies the signing key trusted for its packages.

**Progress**:
The furthest page or playback position reached for a **Chapter** or **Episode**, along with its completion state.

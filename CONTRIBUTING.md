# Contributing

## Setup

Use JDK 17 and the Android SDK installed by Android Studio. Build from the repository root:

```bash
./gradlew clean build
```

## Rules

- Keep library modules independent from `sample`, applications, DI frameworks, and navigation frameworks.
- Keep new optional capabilities in a dedicated module when they materially increase the dependency tree.
- Do not add stub APIs, `TODO()` implementations, or fake results. Discuss proposed features in an issue before adding public APIs.
- Add or update tests for behavior changes, including error handling and resource cleanup.
- Preserve the zero-based page-index convention in public APIs and document any experimental API before exposing it.
- Do not commit signing keys, Maven credentials, tokens, private PDFs, or user data.

## Pull requests

Include the affected modules, test evidence, and any public API or binary-compatibility impact. Run `./gradlew clean build` before requesting review.

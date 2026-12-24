# Committed Mornye Kotlin Bindings

`kotlin/` holds the UniFFI-generated Kotlin bindings for the Mornye Rust
backend (package `com.mornye.backend`). They are generated code — do not edit
them by hand.

They are committed to the repository so a clean checkout (including CI, which
does not build the Rust backend) can compile the app module: `app/build.gradle.kts`
adds `../mornye_rust_backend/bindings/kotlin` as a Kotlin source directory.

## Regenerating

Regenerate whenever the Rust API exported by `mornye-mobile` changes:

```bash
bash scripts/build_mornye_rust.sh host
cp -R mornye_rust_backend/target/bindings/kotlin/. mornye_rust_backend/bindings/kotlin/
```

Then commit the updated files under `kotlin/` together with the Rust change.

`uniffi.toml` sets `disable_java_cleaner = true` so the generated bindings
use only the JNA cleaner: `java.lang.ref.Cleaner` requires API 33 (minSdk is
26) and fails Android Lint's NewApi check.

Note: only the Kotlin bindings are committed. The native library
(`libmornye_mobile.so`) is still build output under
`mornye_rust_backend/target/android/jniLibs/` and is not tracked.

# Contributing to PFOS

## Local Setup

1. **Install JDK 25** (macOS / Linux / Windows):
   - macOS (Homebrew / Amazon Corretto 25): install Corretto 25 or Temurin 25 and set `JAVA_HOME`:
     ```zsh
     export JAVA_HOME=$(/usr/libexec/java_home -v 25)
     ```
   - Verify `.java-version` matches `25`.
2. **Use the Maven Wrapper**:
   Always run `./mvnw` instead of a global `mvn` installation. The build enforces Maven `[3.9,4)` and Java `[25,26)`.
3. **Install pre-commit hooks (gitleaks)**:
   ```zsh
   pre-commit install
   pre-commit run --all-files
   ```

## Build & Commit Rules

- Run `./mvnw -B verify` before committing.
- Never commit secrets; `.env`, `deploy/secrets/`, `*.key`, and `*.age` are git-ignored and scanned by `gitleaks`.
- Never use `System.out`, `System.err`, `java.util.logging`, or field injection in Java code (enforced by ArchUnit).
- Keep dependencies on Maven Central (`requireNoRepositories`) and pin plugin versions in `build/pfos-parent/pom.xml`.

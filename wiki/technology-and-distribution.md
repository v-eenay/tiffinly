# Technology versions and self-contained distribution

The user's later request requires the latest stable versions of the technologies used and an app that does not require the user to install application runtimes or a database separately. This updates the older specification's LTS-only Java and JUnit 5 choices. No application, dependency lock, installer or compatibility test exists in this workspace yet.

## Version policy

- At project setup and before each release, check the latest generally available, non-preview release of each direct runtime, build and test dependency and the actual resolved transitive dependencies. Include the JDK, JavaFX modules, Spring Boot/Framework, Maven/plugins, HikariCP, SQLite JDBC/embedded SQLite, Flyway, SLF4J/logging provider, JUnit, AssertJ, ArchUnit and any TestFX, UUID, CSV, audio or printer libraries actually selected.
- Select the latest stable versions requested by the user, check upstream compatibility, security advisories, licenses, supported OS/CPU and database support, then pin exact versions and a tested JDK build. Do not use snapshots, version ranges or floating `LATEST` in a release. Record resolved dependency tree, runtime image and version/checksum evidence for the actual artifact.
- A Spring Boot dependency-management BOM may deliberately choose older versions than upstream's newest individual releases. Compare its resolved tree to current upstream stable releases, not just the Boot version. Verify any overrides against Boot and each other; if latest versions cannot be made compatible or a dependency is unsupported, report the conflict and request a decision rather than silently claiming the requirement is met or shipping an untested override.
- "Latest" is a point-in-time property of a built release, not a guarantee that an offline installation stays newest automatically. Periodically review updates, rebuild and regression-test the complete package, then distribute a new tested installer through the chosen release process. The installed app does not download components at runtime.

## Research snapshot

Observed on 2026-12-08 from upstream pages; these are **candidates, not selected or compatibility-tested project dependencies**. Recheck all versions when actual implementation starts and before release. Product pages and release lists can change independently; exact patched JDK vendor/build and target-platform binaries remain to be selected.

| Component | Upstream observation | Evidence / qualification |
| --- | --- | --- |
| OpenJDK | 27.0.1.1 GA | [JDK 27 builds](https://jdk.java.net/27/). The newest GA is not necessarily an LTS release; the user requested latest, not latest LTS. |
| JavaFX | 27.0.1.1 | [OpenJFX production builds](https://jdk.java.net/javafx27/) say JDK 25+ and recommend JDK 27; platform-specific modules/JMODs are required. |
| Spring Boot | 4.2.0 | [Project page](https://spring.io/projects/spring-boot) and [system requirements](https://docs.spring.io/spring-boot/system-requirements.html) identify Boot 4.2.0, Java 17-27 and Spring Framework 7.1.0+. Other dependencies may have additional constraints. |
| Maven | 3.10.2 | [Apache Maven download](https://maven.apache.org/download.cgi) labels this the current stable release; Maven 4 RC is a preview, not a stable substitute. |
| SQLite JDBC / embedded SQLite | 3.54.1.0 / 3.54.1 | [Driver release](https://github.com/xerial/sqlite-jdbc/releases/tag/3.54.1.0) reports the bundled engine version. Verify the actual packaged native engine with `SELECT sqlite_version()` and ensure the WAL-reset fix is present. |
| Flyway | 13.13.0 | [Flyway releases](https://github.com/flyway/flyway/releases) show this version. Verify Java API, SQLite support, required artifacts and license with the selected Boot version; the vendor docs page was unavailable during this research. |
| HikariCP | 7.1.0 | [Project README](https://github.com/brettwooldridge/HikariCP) lists this Java 11+ artifact; independently confirm the latest published artifact and BOM compatibility. |
| JUnit | 6.1.3 | [JUnit release list](https://github.com/junit-team/junit-framework/releases) labels this latest; 6.2.0-M1 is a prerelease. Verify test integration and plugin support. |
| AssertJ | 3.27.7 | [AssertJ releases](https://github.com/assertj/assertj/releases) label this latest; confirm current Maven artifact and selected JDK compatibility. |
| ArchUnit | 1.5.1 | [ArchUnit releases](https://github.com/TNG/ArchUnit/releases) list 1.5.1; 1.5.0 release notes mention Java 27 and JUnit 6 integration. Verify the chosen artifacts. |
| TestFX | Not yet verified as a current artifact | [GitHub releases](https://github.com/TestFX/TestFX/releases) label 4.0.17 latest, dated 2023; do not assume that is the latest Maven artifact or works with JDK/JavaFX/JUnit 6. Run a smoke-test compatibility spike before committing to it. |
| SLF4J, logging provider and Maven plugins | Not yet independently verified | Discover exact latest stable artifacts and compatibility during setup; do not assume Spring Boot's managed versions are latest. |

## Installer contract

For every explicitly supported OS/CPU combination, provide a native installer containing the tested application, compatible Java runtime image, JavaFX modules/native binaries, Spring and other application libraries, Flyway migrations, SQLite JDBC **including matching native SQLite library**, and required offline resources and chosen audio implementation/assets. No separate JDK/JRE, JavaFX SDK, Maven, SQLite server/CLI, Flyway CLI, internet download or package manager is required on the user's machine. Developer build tools run only on the build machine.

`jpackage` packages an app image with a `jlink` runtime; JavaFX is a separate platform-specific dependency and is not included merely because a JDK is bundled. JDBC native libraries must be present in the selected xerial artifact or alongside the app, and its extraction/loading must work with user permissions. Include module/service provider metadata, migrations and offline resources. Spring Boot executable nested JAR loading, JavaFX module-path configuration, reflection and service discovery must be tested in the **installed launcher**, not assumed to work because development launch does. Oracle documents that JDK 25+ `jpackage` images omit service binding by default; determine and test required modules and service bindings rather than blindly shrinking the runtime.

The installer cannot bundle a universal operating system or guarantee execution on every OS version/CPU. The actual support matrix, hardware, signing, permissions, minimum OS and disk requirements must be chosen and tested. Operating-system facilities and device drivers are distinct from application runtimes: prefer a printer transport that works with built-in OS facilities, but the unknown printer may require a vendor driver. Do not promise driver-free operation until the selected hardware is tested on a clean supported machine. For offline announcements, bundle licensed prerecorded clips or another self-contained implementation appropriate to the approved language; do not depend on downloading a TTS engine or voice package. The precise language/audio choice remains open.

`jpackage` native packages are built on their respective target OS. Windows builds need the supported WiX build tool on the **build machine**, not the target PC; verify tooling for the chosen JDK. Build/test each target separately. An installer may require OS permission to write its installation location; this is not a request for the user to install a runtime. Keep the writable database, backups and logs in the user data directory, outside installed application files. A separate Windows/macOS/Linux package is required for each supported platform; Windows is currently an assumption, not an approved universal support matrix.

## Release gate

1. On a clean VM or machine for each supported OS/CPU, with no preinstalled Java/JDK, JavaFX, Maven, SQLite, Flyway, Python, Node or extra TTS package, disconnect networking and install the produced artifact. Test from its normal desktop/menu launcher, not a development shell.
2. Verify first launch, menu/session/order/payment flow, migrations and embedded SQLite version, app restart, CSV, local backup/restore and offline announcement. Use development/file printer without hardware and test the actual supported printer and monitor separately; document any OS/driver requirement found.
3. Check no missing native libraries, external tools or remote assets, and no network access is required. Inspect runtime and dependency manifests and verify the installed executable uses its bundled runtime, even if a different global Java is installed.
4. Upgrade an existing installation containing representative data, verify migration and integrity, and exercise reinstall/uninstall without unapproved removal of user data. Test failure/recovery for interrupted upgrades. Verify signing/integrity according to the final target platform policy.
5. Archive exact versions, artifact checksums, test output and target specifications. A clean install test must pass before saying the app is self-contained; documentation alone cannot establish this.

Sources: [Oracle packaging overview](https://docs.oracle.com/en/java/javase/25/jpackage/packaging-overview.html), [OpenJFX](https://openjfx.io/openjfx-docs/), [xerial JDBC distribution](https://github.com/xerial/sqlite-jdbc), [Flyway SQLite source documentation](https://github.com/flyway/flyway/blob/main/documentation/Reference/Database%20Driver%20Reference/SQLite.md).
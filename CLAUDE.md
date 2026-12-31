# CLAUDE.md

This file provides guidance to Claude Code when working with code in the TG repository and TG-based applications.

## Overview

Trident Genesis (TG) is an enterprise application platform implementing the RESTful Objects architectural pattern.
It provides a Domain-Driven Design framework with a rich domain model, sophisticated query language (EQL), and complete application stack from data persistence to web UI.

## Common Development Commands

### Building
```bash
mvn clean install -Dmaven.javadoc.skip=true -DdatabaseUri.prefix=//localhost:5432/ci_ -Dfork.count=4   # Clean build
mvn clean install -DskipTests -DdatabaseUri.prefix=//localhost:5432/ci_ -Dfork.count=4                 # Without tests
mvn clean install -pl platform-pojo-bl -am                                                              # Specific module
mvn clean deploy                                                                                        # Deploy
```

### Testing
```bash
mvn clean test -Dmaven.javadoc.skip=true -Dfork.count=4 -DdatabaseUri.prefix=//localhost:5432/ci_                                                                                # PostgreSQL
mvn test -Dmaven.javadoc.skip=true -Dfork.count=4 -DdatabaseUri.prefix=//localhost:1433;encrypt=true;trustServerCertificate=true;sendStringParametersAsUnicode=false;databaseName=ci_  # SQL Server
```

**Mutation-check every test you add or change.**
A passing test proves nothing until it has been seen to fail: break the code it covers (drop an argument, invert a condition, return a constant), confirm that the intended test — and only that test — fails, then revert.
Assertions that hold whether or not the code under test did anything are common, especially negative ones (`assertFalse`, `isEmpty`) whose fixture yields the same answer either way, and mutation of a loaded entity whose setter might not have assigned.

**Mutating an upstream module requires `-am`.**
`mvn test -pl platform-dao` resolves `platform-pojo-bl` from `~/.m2`, so an uncommitted edit there is invisible to the run and *every* mutation of it looks uncaught — a false all-clear.
Use `mvn test -pl platform-dao -am -Dtest=SomeTest -DfailIfNoTests=false …`, or install the upstream module first.

### Version Management
```bash
./tg-update-version.sh 2.1.0-SNAPSHOT          # Update version (recommended)
```

### Releasing
```bash
./tg-release.sh 2.1.0 2.1.1-SNAPSHOT '//localhost:5432/ci_' 4 develop
# Args: release-version, next-snapshot, db-uri-prefix, fork-count, base-branch
```
Before any change, the script verifies that the release version consists of dot-separated numbers, and that the next development version is a newer such version followed by `-SNAPSHOT`.
Release follows Git Flow: create release branch → set version → merge to master → tag → build & deploy → merge back → set next SNAPSHOT → push.
Includes automatic rollback on failure.
Requires Maven deploy credentials and Git push privileges.

## Module Structure

The platform targets **Java 25**:

| Module | Purpose |
|--------|---------|
| `platform-annotations` | Core annotations for entity definition |
| `platform-annotation-processors` | Compile-time annotation processing and metamodel generation |
| `platform-annotation-processors-test` | Tests for annotation processors |
| `platform-pojo-bl` | Business logic layer with domain model foundation |
| `platform-dao` | Data access layer with EQL, Hibernate, and GraphQL Web API |
| `platform-web-resources` | REST API layer |
| `platform-web-ui` | Web UI framework with Entity Centre and Master patterns |
| `platform-db-evolution` | Database migration and evolution tools |
| `platform-eql-grammar` | ANTLR-based EQL parser and compiler |
| `platform-benchmark` | Performance benchmarking tools |
| `platform-bom` | Bill of materials pinning the versions of all published platform artifacts, for end projects to import |

LaTeX documentation in `platform-doc/`.

## Critical Design Gotchas

These apply regardless of topic.
Topic-specific gotchas live in each directory's `quick-reference.md`.

1. **`co()` vs `co$()`**: `co()` returns uninstrumented (read-only) entities; `co$()` returns instrumented with change tracking.
   Using the wrong one causes subtle bugs.
2. **Definers fire on successful property change AND once per property post-load — never during the load itself.**
   On user mutation: the `@AfterChange` handler runs synchronously after the setter, after validators have accepted the new value.
   On DB load: TG sets all property values first via *direct field writes* (bypassing setters/validators/definers), then `DefinersExecutor` walks the object graph and invokes each property's `@AfterChange` handler.
   Consequence: all sibling properties have their loaded values by the time any definer fires — so it is safe to read them and there is no per-declaration-order race.
3. **Validators do NOT fire at DB load.**
   `@BeforeChange` handlers are wired through `ObservableMutatorInterceptor`, which only intercepts setter method calls.
   Load uses direct field writes, so no validator runs.
   To surface a load-time message on a property (warning, info, error), use a definer that calls `metaProp.setDomainValidationResult(...)`.
4. **No-op setters short-circuit both validators and definers.**
   `ObservableMutatorInterceptor` skips validation and the `@AfterChange` handler when `equalsEx(currValue, newValue)` returns true.
   So `setX(null)` on an entity whose current `X` is already null fires neither — relevant when writing tests that try to provoke a validator on the loaded value (set a different value first to clear, then re-set the value you want to provoke).
5. **`isInitialising()` in definers**: Definers execute during DB retrieval AND user mutations.
   Check `entity.isInitialising()` to distinguish.
   It is `true` from `beginInitialising()` until `endInitialising()` (called per-entity at the end of `DefinersExecutor.explore`).
6. **Definer mutations are not silent**: Setting a property from a definer triggers the full validation chain via `ObservableMutatorInterceptor`.
7. **`@Observable` self-invocation IS intercepted (unlike Spring AOP).**
   Guice intercepts `@Observable` via Byte Buddy *subclass* proxies, so `this.setX(...)` from inside an entity goes through `ObservableMutatorInterceptor` just like an external call — validators, definers, and `MetaProperty.setAssigned` all fire.
   The enum-on-String idiom relies on this: a public `setKind(Kind)` calling `this.setKind(kind.name())` against a protected `@Observable` String setter is fully observed (e.g. `AbstractFunctionalEntityForCompoundMenuItemWithCustomCanLeave.setLeaveReason`).
8. **`isDirty()` before side effects**: In DAO `save()`, check property dirtiness before cascading updates.
9. **`try-with-resources` with `stream()`**: Entity streams hold database resources that must be closed.
   Reserve `co.stream(qem)` for large or unbounded results; for small, bounded ones (e.g. a selection by IDs) use `co.getAllEntities(qem)` — nothing to close, no `try` block.
10. **Fetch model instrumentation precedence**: If a fetch model is instrumented, entities *are* instrumented even if `QueryExecutionModel` is lightweight.
11. **`IDates.now()` is business time, not a reliable instant.**
    In the independent time-zone mode, it returns the wall time of the request time-zone — taken from the client's `Time-Zone` header — with the server time-zone, which shifts the instant by their offset; `IUniversalConstants.now()` delegates to it.
    Compare with stored instants (e.g., expiry times encoded as epoch milliseconds) using `serverNow()` of `IDates` or `IUniversalConstants` — the current time in the server time-zone on any thread, which tests control as they do `now()` — and measure durations (e.g., for throttling) with a monotonic clock (a Guava `Ticker`, `System.nanoTime()`), as a client can otherwise shift the time.
    Code that reads a clock directly (e.g., a `Ticker`) takes the time, or the clock, as a parameter where tests need to control it (see `testing/quick-reference.md`).
12. **GraphQL API**: Read-only queries only.
    Fields are uncapitalized entity names.
    Token: `GraphiQL_CanExecute_Token`.

## Conventions

**Naming:** Entities = singular nouns (`Vehicle`), Companions = `{Entity}Co`, DAOs = `{Entity}Dao`

**Always use metamodel references** (`Entity_.property()`) instead of string literals in EQL, fetch models, and UI configurations.
Metamodel references implement `CharSequence`, so APIs typed for `CharSequence` (or with a `PropertyMetaModel` overload) accept `Entity_.property()` directly — there is no need to fall back to a `String`.

**Property declaration:** `@IsProperty` + `@Title` + `@MapTo` (for persistent) + `@Observable` on setter.
Validators chain in declaration order.

**Title strings — no backticks, no straight quotes.**
The platform serialises `@Title` / `@EntityTitle` / `@KeyTitle` values (`value` and `desc`) into generated JavaScript as string literals; embedded `` ` `` or `"` characters break that JS at parse time.
If you need quotation marks or an apostrophe, use the Unicode equivalents — U+2019 `’` for apostrophe, U+201C `“` and U+201D `”` for double quotes — they survive serialisation cleanly.
This rule covers only `@Title`/`@EntityTitle`/`@KeyTitle` annotation values; surrounding Javadoc is unrestricted.

**Title constants — opt in when a title is referenced elsewhere.**
The dominant style in the codebase is inline string titles (`@Title(value = "Bowser ID", desc = "...")`); ~97% of `@Title` annotations follow it.
Switch to a `public static final String <PROPERTY>_TITLE = "Title Text";` constant **only when the title appears in more than one place** — typically when another property's `desc` references it (`desc = "... resolved from " + X_TITLE + "."`), or when another file needs the title via static import.
The constant pays off by removing the drift risk between the title string and its references; for single-use titles it's pure boilerplate.
Group related title constants under a single `public static final String` line per the *Grouped constants* convention below.
Example: `MeterReading.TOTAL_READING_TITLE` is declared on the entity because it is statically imported into `Equipment` (and other files) that reference it.

**Code documentation:**
- Each sentence on its own line (better diffs)
- End sentences with a full stop
- Use Markdown for Javadoc (not HTML tags)
- In Javadoc, reference types and their members with Markdown links, not backticks: `[Invisible]`, `[Invisible#centreOnly()]`, `[#centreOnly()]`, or `[invisible properties][Invisible]` for custom text — the Markdown forms of `{@link …}` and `{@linkplain …}`.
  `javadoc` verifies links, IDEs follow them, and refactorings update them.
  Prefer importing the type and linking by its simple name to a fully qualified name, even if the import serves only the Javadoc.
  If the type is not visible from the source file, e.g., it belongs to a module that this one does not depend on, the link cannot resolve, so prefer backticks with a simple name over a fully qualified name.
  Links render only in Javadoc, so backticks suit references in other comments (`//`, `/* */`).
- Use Markdown backticks (`` ` ``) for inline code, other identifiers (e.g., parameter names), and literals; in new code do **not** use the `{@code …}` Javadoc tag (predates Markdown support, is now noise — more characters, breaks Markdown rendering of the surrounding text). Same for paths and shell snippets. Legacy `{@code}` is still widespread; touch it opportunistically rather than mass-rewriting.

**String formatting:** in new code, prefer the `String#formatted` instance method over `String.format(…)`.
Reads as the format string operating on its arguments (`"foo [%s]".formatted(x)`) and avoids the `java.lang.String.format` import.
Legacy `String.format` calls are still common; touch them opportunistically but don't churn unrelated code.

**`Result` factories in validators:** compose formatted results with `Result.failuref(TEMPLATE, args)` / `Result.warningf(TEMPLATE, args)` declared against `ERR_`/`WARN_` template constants — not `failure/warning(value, TEMPLATE.formatted(args))`.
The instance argument is unnecessary for property-validation results, and the `String.format` semantics keep message-equality assertions in tests working unchanged.
When a validator statically imports three or more `Result` members, collapse to `import static ua.com.fielden.platform.error.Result.*;`.

**Companion fetch models are the contract for validators and definers.**
When a validator or definer traverses properties of a related entity (e.g. `WorkOrder.projectLine.expenditureType.woType`), include those paths in the companion-level `FETCH_PROVIDER` — masters, producers and helpers all fetch through it — and have the handler read the getter chain directly.
Do not guard with `Reflector.isPropertyProxied` and skip the check (warnings would be silently missed), and do not fall back to refetching inside the handler (several requests instead of one fetch) — a `StrictProxyException` in some flow marks a fetch-model gap to be fixed at that flow's source.
Null checks are equally out of place: `@Required` properties of fetched persisted entities are invariants; null-check only genuinely optional properties and incoming mutation values.

**Lazy logging:** when a log call requires string formatting, pass a `Supplier` lambda so the formatting cost is paid only when the level is enabled:
```java
LOGGER.info(() -> "…".formatted(args));
LOGGER.error(() -> "…".formatted(args), ex);
```
Constants (`LOGGER.info("static text")`) and parameterised SLF4J/Log4j-style calls (`LOGGER.warn("template [{}]", arg)` — already lazy) do not need a lambda.
When the same formatted message is also needed by surrounding code (e.g. as a response body), format eagerly into a local and pass it to the logger.

**`@Singleton` for stateless / immutable injectables:** default to `@Singleton` (from `jakarta.inject.Singleton` — the in-project convention) for any Guice-injected class whose state is set once at construction and never mutated.
Settings holders (e.g. `WebApiSettings`), stateless services, and IoC-bound utilities all qualify.
Without `@Singleton`, Guice creates a fresh instance per injection point — wasteful, and conceptually wrong for "global app config" or shared infrastructure.
Do **not** apply `@Singleton` to classes that hold per-request / per-thread state, or that are explicitly intended to be re-instantiated.

**Persistent data structures — [vavr](https://vavr.io) is available platform-wide.**
`io.vavr:vavr` is declared in `platform-pojo-bl`, so it reaches TG-based applications transitively and may be used in application code without adding a dependency.
The version is managed centrally in the root `pom.xml`.
Reach for it when a structure is *updated repeatedly along a computation* and each intermediate version must remain intact: vavr path-copies one branch per update, whereas rebuilding a Guava `ImmutableMap` per step is O(n) each time and O(n²) overall.
`PropPathResolver` is the reference example — folding resolution state through `LinkedHashMap`/`HashMap` cut both allocation and time by roughly a third against immutable-collection rebuilding.
It is **not** a general replacement for Guava immutable collections or `java.util`: for a collection built once and then only read, those remain the right choice.

**Grouped constants:** when several `static final` fields of the same type form a logical *set of alternatives* — alternative error messages produced by the same validator, alternative warnings from the same definer, parallel format-string templates — declare them under a single `public static final <Type>` line, separated by commas:
```java
public static final String
    ERR_NO_ROSTERED_DAYS = "Cannot activate: the profile must have at least one rostered day (with Shift Start assigned).",
    ERR_GAPS_IN_DAY_NUMBERS = "Cannot activate: there are gaps in Day numbers. Day count is [%s] but the highest Day number is [%s].";
```
Common cases: validator error messages, named query aliases, related token strings.
When the whole set is also needed as a collection, use an enum instead (see `conventions/quick-reference.md`).

**Use `StandardActions` and `Compound` helpers** for common centre/master actions.

**Client-side imports:** a `.js` module must import every asset it uses, including side-effectful ones such as components, styles and behaviours, even when another module already imports them transitively.
Remove such an import only when the module has genuinely stopped using the asset, never because the graph happens to provide it elsewhere.

**Regular expressions must be safe from runaway backtracking**, both in Java and in JavaScript.
A pattern that can match the same text in many ways tries all of them on a text that does not match, which freezes a browser tab or keeps a server thread busy.
Check every pattern that you add, change or review:
- No repetitions that can match the same characters inside or next to each other, e.g., `(a+)+`, `(\w|\d)*`, `\s*\s*`, or several `.*` in one pattern.
- Escape what users type, and do not convert each of their wildcards to `.*`, as they can type any number of them.
  Find each part once, without going back: with `wildcardPattern` of `editors/tg-highlighter.js` as the example for JavaScript, and with atomic groups (`(?>.*?part)`) or possessive quantifiers (`\w++`) in Java.
- Test a pattern that has several repetitions, or is built from input, with a long text that almost matches, sized so that the test fails rather than hangs if the pattern is unsafe.

**SQL migration scripts** for new persistent entities (in TG-based applications):
- Use `GenDdl` to generate DDL.
  Table names: uppercased entity class + `_`.
  Column names: uppercased property + `_`.
- `boolean` → `char(1) NOT NULL` (`'Y'`/`'N'`).
  Entity references → `bigint` (FK to `_ID`).

## Reference Topics

Each topic directory under `platform-doc/claude/` has a `quick-reference.md` for common lookups and detailed files for full reference.
Read the quick reference first; read the detailed file only when you need depth.
Cross-links from a quick-reference should prefer another quick-reference; from a detailed reference, point to wherever the content lives.

| Directory | Quick reference | Detailed reference |
|---|---|---|
| `entity-model/` | Hierarchy, annotations, property patterns, companions, calculated/synthetic, metamodel | `reference.md` — composite keys, activatable, validators/definers, union entities, producers, ISaveWithFetch, MetaProperty, declarative filters, generative entities |
| `eql/` | Query construction, operators, functions, fetch models | `reference.md` — JOIN patterns, pivot, CASE WHEN, critCondition, QEM, time budget for queries. `design.md` — EQL internals, adding new functions |
| `web-ui/` | Standard actions, criterion/editor types, DSL text editor, centre/master options, main menu | `reference.md` — full builder APIs, DSL text editor (language support, validation), main menu and its security tokens, module icons and glyphs, new and classic navigation (behaviour, Home, the palette, keys, client components and events), recent records and their inclusion by type, menu settings of a user (order, favourites, navigation), Home cards, action config, query enhancers, insertion points, rendering customisers, SSE (incl. the application update notification), sticky toast |
| `testing/` | Fetch patterns, indirect testing, current time in tests, test data caching | `reference.md` — test class layout, DynamicQueryBuilder testing, test configurations (e.g., SSO mode), test clock (fixed and ticking time), web resource testing |
| `security/` | Token templates, main menu item access, Security Matrix, language support of DSL text editors, `@Authorise` usage, CSRF protection, password hashing, login lockout and password reset cooldown, values that stay on the server (`@Invisible`, log references), types of attachments, replacement of sessions and stolen authenticators, SSO session contract | `reference.md` — `@Authorise` + AOP infrastructure, authorization scopes (DAO/Producer/Property/Action), opening of masters and recent records, main menu item access (generated tokens, rules for the menu, centres, custom views and masters, adoption), Security Matrix (filtering by template, filter syntax, what check boxes affect), CSRF protection (cookie attributes, reverse proxy requirements, wiring), returning to a resource after login, password hashing (Argon2id parameters, limits, hashes of earlier versions), login attempt counting, lockout and reset link rules, invisible properties (serialisation, deserialisation, common properties of union entities, keys and union properties, meta-properties), sensitive values in logs, types of attachments and inspection of archives, replacement of sessions (long-running requests, late and lost responses, recognition of stolen authenticators and false alarms, when the authenticating cookie is sent), SSO session contract (session identifiers, when the controller is called, results of `refresh`, SSO sessions without application sessions), runtime-generated audit tokens |
| `auditing/` | @Audited basics, generated types, test config | `reference.md` — full type hierarchy, versioning, runtime plumbing, GenAudit, Web UI |
| `conventions/` | Code structure conventions: closed sets of names as enums | — |

## Specifications

`platform-doc/spec/` holds high-level specifications of TG's internals, for TG developers.
Each feature has a directory of its own, grouped by area, e.g., `mcp/custom-calculated-properties`.
A specification is the reference for the behaviour that it describes: read it before changing or reviewing that behaviour, and change it first when the behaviour changes.

## Development Guidelines

### Keep Documentation up-to-date

Every change should be followed by corresponding changes to the documentation.
This includes comments and documentation within the code, and external documentation, such as design documents, wiki pages, `platform-doc/claude/`, etc.
This rule should be followed when reviewing changes.
Perform documentation lookup efficiently: external documentation is more likely to cover high-level architectural decisions and conventions rather than low-level implementation details.

### Check End-App Copies of Client Code

When changing platform client code, including JS generated from Java, search end-apps for copies of the changed functions by their unchanged lines, not only by changed or removed names, because a copy that lacks a newly added line breaks silently.

### Document What Exists

Documentation states what the code does and why it is as it is.
It does not record why something else is absent.
Do not write that a field, type, parameter or method "is not needed", "would be redundant", or "was considered and rejected".
What does not exist is unbounded, so such a statement could be made about anything, which is why it conveys nothing.
It is also unfalsifiable, so nothing ever prompts its removal and it accumulates.

State the fact positively, on the thing that does exist.
Not "a separate `elementType` is not needed, because `type` already reports the element type", but "for a collectional property, `type` reports the type of its elements".
The same applies to a `TODO` describing a feature nobody has asked for, and to a comment explaining why a simpler implementation was not chosen.

Three things this does not prohibit, because in each the absent thing has a claim on the reader.

1. Choosing between real alternatives.
   Where a reader would otherwise reach for a named, existing mechanism — a platform facility, a library, a standard — say why the implemented design was preferred to it.
2. The boundary of a contract.
   What an API deliberately does not expose is part of what it does expose, and belongs in its documentation, particularly where a developer would otherwise reintroduce it.
3. An annotation that must not be applied.
   Where adding an annotation would be a natural mistake, it stays in view as a comment followed by `-- not here to` and the reason, so that nobody adds it by accident.
   E.g., `UserDao.lockoutUser` performs two steps in separate transactions: `// @SessionRequired(allowNestedScope = false) -- not here to keep user deactivation and deletion of user secrets in separate transactions.`
   Do not flag or remove such comments.
